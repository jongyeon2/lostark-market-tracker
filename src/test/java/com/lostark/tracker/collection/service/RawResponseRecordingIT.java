package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.config.CollectionConfig;
import com.lostark.tracker.collection.domain.ApiRawResponse;
import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.repository.ApiRawResponseRepository;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.lostark.ratelimit.RateLimiterConfig;
import com.lostark.tracker.news.client.LostarkNewsClient;
import com.lostark.tracker.support.PostgresRedisContainers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/** 실제 HTTP 호출의 응답 원본이 운영과 같은 빈 구성으로 {@code api_raw_response}에 저장되는지 검증한다(D2). */
@SpringBootTest
class RawResponseRecordingIT extends PostgresRedisContainers {

    private static final String KEY = "secret-api-key";
    private static final HttpServer SERVER = startServer();

    @Autowired
    LostarkApiClient apiClient;
    @Autowired
    LostarkNewsClient newsClient;
    @Autowired
    ApiRawResponseRepository rawResponseRepository;
    @Autowired
    CollectionRunRepository collectionRunRepository;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    StringRedisTemplate redis;
    @Autowired
    @Qualifier(CollectionConfig.RAW_RESPONSE_EXECUTOR)
    ThreadPoolTaskExecutor rawResponseExecutor;

    @DynamicPropertySource
    static void lostarkApi(DynamicPropertyRegistry registry) {
        registry.add("lostark.api.base-url", () -> "http://localhost:" + SERVER.getAddress().getPort());
        registry.add("lostark.api.key", () -> KEY);
    }

    /** 품목명이 "점검"이면 HTML 503, "한도"면 429, 그 밖에는 정상 응답. */
    private static HttpServer startServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                boolean maintenance = request.contains("점검");
                int status = maintenance ? 503 : request.contains("한도") ? 429 : 200;
                String body = maintenance ? "<html>점검 중</html>"
                        : exchange.getRequestURI().getPath().startsWith("/news") ? "[]"
                        : """
                        {"PageNo":1,"PageSize":10,"TotalCount":1,
                         "Items":[{"Id":1001,"Name":"수호석 조각","CurrentMinPrice":7,"NewField":"아직 모르는 값"}]}""";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type",
                        maintenance ? "text/html; charset=utf-8" : "application/json; charset=utf-8");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterAll
    static void stopServer() {
        SERVER.stop(0);
    }

    @BeforeEach
    void clean() {
        rawResponseRepository.deleteAll();
        collectionRunRepository.deleteAll();
        redis.delete(RateLimiterConfig.BUCKET_KEY);
    }

    /** Redis 컨테이너는 다른 IT와 함께 쓰므로 잠근 게이트를 남기지 않는다. */
    @AfterEach
    void openTheGate() {
        redis.delete(RateLimiterConfig.BUCKET_KEY);
    }

    @Test
    void savesTheWholeResponseSoItCanBeReadAgainLater() throws Exception {
        Long runId = collectionRunRepository
                .save(new CollectionRun(OffsetDateTime.now(), null, 1, 0, 0, "RUNNING")).getId();

        apiClient.searchMarketItems("50010", "수호석 조각", runId);

        ApiRawResponse row = savedRows(1).get(0);
        assertThat(row.getEndpoint()).isEqualTo("POST /markets/items");
        assertThat(row.getRequestKey()).isEqualTo("50010:수호석 조각");
        assertThat(row.getHttpStatus()).isEqualTo(200);
        assertThat(row.getCollectionRunId()).isEqualTo(runId);
        // 지금 코드가 읽지 않는 필드도 SQL로 바로 꺼낼 수 있다.
        assertThat(jdbc.queryForObject("SELECT payload->'Items'->0->>'NewField' FROM api_raw_response", String.class))
                .isEqualTo("아직 모르는 값");
        assertThat(jdbc.queryForObject("SELECT r::text FROM api_raw_response r", String.class)).doesNotContain(KEY);
    }

    @Test
    void savesAnErrorPageThatIsNotJson() throws Exception {
        catchThrowable(() -> apiClient.searchMarketItems("50010", "점검", null));

        ApiRawResponse row = savedRows(1).get(0);
        assertThat(row.getHttpStatus()).isEqualTo(503);
        assertThat(row.getPayload()).isEqualTo("\"<html>점검 중</html>\"");
    }

    @Test
    void savesNewsButNotUserSearches() throws Exception {
        newsClient.fetchNotices();
        apiClient.searchMarket("50010", null, null, 1, "GRADE", "ASC");

        ApiRawResponse row = savedRows(1).get(0);
        assertThat(row.getEndpoint()).isEqualTo("GET /news/notices");
        assertThat(row.getRequestKey()).isNull();
        assertThat(row.getCollectionRunId()).isNull();
    }

    /** 429 하나가 모든 클라이언트를 멈추고, 나가지 않은 호출은 응답 원본에도 남지 않는다(D5). */
    @Test
    void after429NoCallLeavesSoNothingMoreIsSaved() throws Exception {
        assertThat(catchThrowable(() -> apiClient.searchMarketItems("50010", "한도", null)))
                .isInstanceOf(RateLimitedApiException.class);

        assertThat(catchThrowable(() -> apiClient.searchMarketItems("50010", "수호석 조각", null)))
                .isInstanceOf(RateLimitedApiException.class);
        assertThat(catchThrowable(() -> apiClient.getMarketOptions())).isInstanceOf(RateLimitedApiException.class);

        assertThat(savedRows(1).get(0).getHttpStatus()).isEqualTo(429);
    }

    /** 저장은 스레드 하나가 순서대로 하므로, 빈 작업 하나가 끝나면 앞의 저장도 모두 끝난 것이다. */
    private List<ApiRawResponse> savedRows(int expected) throws Exception {
        rawResponseExecutor.submit(() -> { }).get(10, TimeUnit.SECONDS);
        List<ApiRawResponse> rows = rawResponseRepository.findAll();
        assertThat(rows).extracting(r -> r.getEndpoint() + " " + r.getRequestKey() + " " + r.getHttpStatus()
                + " run=" + r.getCollectionRunId()).hasSize(expected);
        return rows;
    }
}
