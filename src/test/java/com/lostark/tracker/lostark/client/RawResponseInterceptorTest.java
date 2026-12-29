package com.lostark.tracker.lostark.client;

import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * 응답 원본을 기록해도 호출자가 보는 결과가 바뀌지 않는다는 것을 증명한다. 타임아웃과 끊긴 본문은 가짜 서버로 재현되지
 * 않으므로, 운영과 같은 요청 팩토리로 실제 HTTP 서버를 호출한다.
 */
class RawResponseInterceptorTest {

    private static final String KEY = "secret-api-key";
    private static final String OK_BODY = """
            {"PageNo":1,"PageSize":10,"TotalCount":1,
             "Items":[{"Id":1001,"Name":"수호석 조각","CurrentMinPrice":7,"RecentPrice":8}]}""";

    private record Stored(RecordedCall call, Integer httpStatus, String body) {
    }

    private final List<Stored> stored = new ArrayList<>();
    private final RawResponseSink sink = (call, calledAt, httpStatus, body) ->
            stored.add(new Stored(call, httpStatus, body == null ? null : new String(body, StandardCharsets.UTF_8)));

    private ExecutorService serverThreads;
    private HttpServer server;

    /** 주소의 첫 경로가 서버의 동작을 정한다. */
    @BeforeEach
    void startServer() throws IOException {
        serverThreads = Executors.newVirtualThreadPerTaskExecutor();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(serverThreads);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            String scenario = exchange.getRequestURI().getPath().split("/")[1];
            byte[] ok = OK_BODY.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            switch (scenario) {
                case "ok" -> {
                    exchange.sendResponseHeaders(200, ok.length);
                    exchange.getResponseBody().write(ok);
                }
                case "slow" -> {
                    sleep(Duration.ofSeconds(1));
                    exchange.sendResponseHeaders(200, ok.length);
                }
                case "stalled-body" -> {
                    exchange.sendResponseHeaders(200, ok.length);
                    exchange.getResponseBody().write(ok, 0, 10);
                    exchange.getResponseBody().flush();
                    sleep(Duration.ofSeconds(1));
                }
                case "broken-json" -> {
                    byte[] broken = "{\"Items\":[".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, broken.length);
                    exchange.getResponseBody().write(broken);
                }
                case "429" -> {
                    exchange.getResponseHeaders().add("Retry-After", "7");
                    exchange.sendResponseHeaders(429, -1);
                }
                default -> {
                    byte[] error = ("{\"Message\":\"" + scenario + "\"}").getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(Integer.parseInt(scenario), error.length);
                    exchange.getResponseBody().write(error);
                }
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        serverThreads.shutdownNow();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ok", "400", "401", "403", "429", "500", "503", "slow", "stalled-body", "broken-json"})
    void recordingDoesNotChangeWhatTheCallerSees(String scenario) {
        List<Function<LostarkApiClient, Object>> calls = List.of(
                client -> client.searchMarketItems("50010", "수호석 조각", 1L),
                client -> client.getItemDetails(1001L),
                client -> client.searchMarket("50010", null, null, 1, "GRADE", "ASC"));

        for (Function<LostarkApiClient, Object> call : calls) {
            assertThat(resultOf(call, client(scenario, recording(sink))))
                    .isEqualTo(resultOf(call, client(scenario, null)));
        }
        // 검색과 상세만 남고, 이용자의 실시간 검색(searchMarket)은 남지 않는다.
        assertThat(stored).extracting(s -> s.call().endpoint())
                .containsExactly("POST /markets/items", "GET /markets/items/{id}");
    }

    @Test
    void keepsWhatWasAskedAndTheExactResponse() {
        client("ok", recording(sink)).searchMarketItems("50010", "수호석 조각", 42L);

        assertThat(stored).containsExactly(
                new Stored(new RecordedCall("POST /markets/items", "50010:수호석 조각", 42L), 200, OK_BODY));
        assertThat(stored.toString()).doesNotContain(KEY);
    }

    @Test
    void keepsCallsThatGotNoFullResponse() {
        catchThrowable(() -> client("slow", recording(sink)).getItemDetails(1001L));
        catchThrowable(() -> client("slow", recording(sink)).searchMarketItems("50010", "x", 1L));
        catchThrowable(() -> client("stalled-body", recording(sink)).getItemDetails(1001L));

        assertThat(stored).extracting(Stored::httpStatus).containsExactly(null, null, 200);
        assertThat(stored).extracting(Stored::body).containsOnlyNulls();
    }

    @Test
    void aBrokenSinkDoesNotBreakTheCall() {
        RawResponseSink broken = (call, calledAt, httpStatus, body) -> {
            throw new IllegalStateException("queue full");
        };

        assertThat(client("ok", recording(broken)).searchMarketItems("50010", "x", 1L).items()).hasSize(1);
        assertThat(catchThrowable(() -> client("429", recording(broken)).searchMarketItems("50010", "x", 1L)))
                .isInstanceOfSatisfying(RateLimitedApiException.class,
                        e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(7));
    }

    private LostarkApiClient client(String scenario, ClientHttpRequestInterceptor interceptor) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory(); // ApiClientConfig와 같은 팩토리
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofMillis(300));
        RestClient.Builder builder = RestClient.builder().requestFactory(factory);
        if (interceptor != null) {
            builder.requestInterceptor(interceptor);
        }
        return new LostarkApiClient(builder,
                "http://localhost:" + server.getAddress().getPort() + "/" + scenario, KEY);
    }

    private static RawResponseInterceptor recording(RawResponseSink sink) {
        return new RawResponseInterceptor(sink, Clock.systemUTC());
    }

    /** 성공이면 결과 값, 실패면 예외의 종류·메시지·Retry-After. */
    private static Object resultOf(Function<LostarkApiClient, Object> call, LostarkApiClient client) {
        try {
            return call.apply(client);
        } catch (RuntimeException e) {
            Object retryAfter = e instanceof RateLimitedApiException limited ? limited.getRetryAfterSeconds() : null;
            return e.getClass().getName() + " | " + e.getMessage() + " | " + retryAfter;
        }
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
