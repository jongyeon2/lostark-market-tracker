package com.lostark.tracker.lostark.client;

import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.lostark.error.TransientApiException;
import com.lostark.tracker.lostark.ratelimit.ApiCallGate;
import com.lostark.tracker.lostark.ratelimit.ApiCallGate.Priority;
import com.lostark.tracker.news.client.LostarkNewsClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Named.named;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** 로스트아크로 나가는 모든 호출이 게이트를 지나는지 검증한다(D5). */
class ApiCallGateInterceptorTest {

    private record Clients(LostarkApiClient api, LostarkNewsClient news) {
    }

    private final ApiCallGate gate = mock(ApiCallGate.class);
    private final RestClient.Builder builder =
            RestClient.builder().requestInterceptor(new ApiCallGateInterceptor(gate));
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final Clients clients = new Clients(new LostarkApiClient(builder, "https://lostark.test", "key"),
            new LostarkNewsClient(builder, "https://lostark.test", "key"));

    static Stream<Arguments> everyCall() {
        return Stream.of(
                call("searchMarketItems", c -> c.api().searchMarketItems("50010", "x", null), "{}", Priority.COLLECT),
                call("getItemDetails", c -> c.api().getItemDetails(1L), "[]", Priority.BACKFILL),
                call("getItemDetail", c -> c.api().getItemDetail(1L), "[]", Priority.BACKFILL),
                call("searchMarket", c -> c.api().searchMarket("20000", null, null, 1, "GRADE", "ASC"), "{}",
                        Priority.USER_SEARCH),
                call("getMarketOptions", c -> c.api().getMarketOptions(), "{}", Priority.USER_SEARCH),
                call("fetchEvents", c -> c.news().fetchEvents(), "[]", Priority.NEWS),
                call("fetchNotices", c -> c.news().fetchNotices(), "[]", Priority.NEWS));
    }

    private static Arguments call(String name, Consumer<Clients> call, String responseBody, Priority priority) {
        return arguments(named(name, call), responseBody, priority);
    }

    @ParameterizedTest(name = "{0} -> {2}")
    @MethodSource("everyCall")
    void everyCallTakesATokenWithItsPriority(Consumer<Clients> call, String responseBody, Priority priority) {
        server.expect(anything()).andRespond(withSuccess(responseBody, MediaType.APPLICATION_JSON));

        call.accept(clients);

        verify(gate).acquire(priority);
        verify(gate, never()).closeAfterTooManyRequests(any());
        server.verify();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyCall")
    void aRefusedCallNeverLeaves(Consumer<Clients> call, String responseBody, Priority priority) {
        doThrow(new RateLimitedApiException("full")).when(gate).acquire(priority);
        server.expect(ExpectedCount.never(), anything());

        assertThatThrownBy(() -> call.accept(clients)).isInstanceOf(RateLimitedApiException.class);

        server.verify();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyCall")
    void a429FromAnyCallClosesTheGate(Consumer<Clients> call, String responseBody, Priority priority) {
        server.expect(anything()).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "7"));

        assertThatThrownBy(() -> call.accept(clients)).isInstanceOf(RuntimeException.class);

        verify(gate).closeAfterTooManyRequests(7);
    }

    @Test
    void a429WithoutAUsableRetryAfterStillClosesTheGate() {
        server.expect(anything()).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(anything()).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                .header("Retry-After", "Tue, 29 Dec 2026 08:00:00 GMT"));

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> clients.api().getMarketOptions()).isInstanceOf(RateLimitedApiException.class);
        }

        verify(gate, times(2)).closeAfterTooManyRequests(null);
    }

    @Test
    void everyRetryTakesItsOwnToken() {
        server.expect(ExpectedCount.times(3), anything()).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        RetryPolicy retryPolicy = new RetryPolicy(3, 1, millis -> { });

        assertThatThrownBy(() -> retryPolicy.execute(() -> clients.api().searchMarketItems("50010", "x", null)))
                .isInstanceOf(TransientApiException.class);

        verify(gate, times(3)).acquire(Priority.COLLECT);
        server.verify();
    }

    @Test
    void aCallWithoutAPriorityFailsInsteadOfSkippingTheGate() {
        server.expect(ExpectedCount.never(), anything());

        assertThatThrownBy(() -> builder.build().get().uri("https://lostark.test/new").retrieve().toBodilessEntity())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("/new");

        server.verify();
    }
}
