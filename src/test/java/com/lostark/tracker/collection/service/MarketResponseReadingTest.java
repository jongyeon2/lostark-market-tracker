package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.domain.ItemOutcome;
import com.lostark.tracker.collection.service.ItemFetchService.FetchTarget;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.client.RetryPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 거래소 응답에서 값이 빠지거나(누락) null로 왔을 때 수집 결과가 어떻게 되는지 확인한다. 지켜야 할 것은 두 가지다.
 * 쓰지 않는 값이 비었다고 수집이 멈추면 안 되고, 품목 번호나 가격이 비었을 때 0 같은 가짜 값이 저장되면 안 된다.
 */
class MarketResponseReadingTest {

    /** 거래 조건 구분이 없는 품목과, 거래 조건이 "1회"인 품목. */
    private static final FetchTarget PLAIN = new FetchTarget(1L, "100", null);
    private static final FetchTarget TRADE_ONCE = new FetchTarget(2L, "200", 1);

    private static final String GOOD_ROW = """
            {"Id":100,"Name":"품목","CurrentMinPrice":500,"RecentPrice":490,"YDayAvgPrice":495.5}""";

    /** 페이지 번호와 전체 개수는 수집에 쓰지 않으므로, 비어 있어도 가격은 그대로 받아야 한다. */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"Items\":[%s]}",
            "{\"PageNo\":null,\"PageSize\":null,\"TotalCount\":null,\"Items\":[%s]}",
            "{\"PageNo\":1,\"PageSize\":10,\"TotalCount\":1,\"NewField\":{\"a\":1},\"Items\":[%s]}",
    })
    void aBlankPageFieldDoesNotStopCollection(String response) {
        ItemFetchResult result = fetch(PLAIN, response.formatted(GOOD_ROW));

        assertThat(result.outcome()).isEqualTo(ItemOutcome.SUCCESS);
        assertThat(result.minPrice()).isEqualTo(500L);
        assertThat(result.recentPrice()).isEqualTo(490L);
        assertThat(result.yDayAvgPrice()).isEqualTo(495.5);
    }

    /** 응답 뒤에 다른 글자가 붙어 와도 앞의 시세는 읽는다. */
    @Test
    void textAfterTheResponseDoesNotStopCollection() {
        ItemFetchResult result = fetch(PLAIN, "{\"Items\":[" + GOOD_ROW + "]} {}");

        assertThat(result.outcome()).isEqualTo(ItemOutcome.SUCCESS);
        assertThat(result.minPrice()).isEqualTo(500L);
    }

    /** 번호가 없는 행은 어떤 품목과도 맞지 않는다. 같은 응답의 정상 행은 영향을 받지 않는다. */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"Name\":\"품목\",\"CurrentMinPrice\":7}",
            "{\"Id\":null,\"Name\":\"품목\",\"CurrentMinPrice\":7}",
    })
    void aRowWithoutAnIdIsNeverStoredAsAPrice(String brokenRow) {
        ItemFetchResult alone = fetch(PLAIN, "{\"Items\":[" + brokenRow + "]}");
        assertThat(alone.outcome()).isEqualTo(ItemOutcome.NOT_FOUND);
        assertThat(alone.minPrice()).isNull();

        ItemFetchResult withGoodRow = fetch(PLAIN, "{\"Items\":[" + brokenRow + "," + GOOD_ROW + "]}");
        assertThat(withGoodRow.minPrice()).isEqualTo(500L);
    }

    /** 가격이 없으면 0이 아니라 "없음"이다. */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"Id\":100,\"Name\":\"품목\"}",
            "{\"Id\":100,\"Name\":\"품목\",\"CurrentMinPrice\":null,\"RecentPrice\":null,\"YDayAvgPrice\":null}",
    })
    void aBlankPriceStaysEmptyInsteadOfZero(String row) {
        ItemFetchResult result = fetch(PLAIN, "{\"Items\":[" + row + "]}");

        assertThat(result.outcome()).isEqualTo(ItemOutcome.SUCCESS);
        assertThat(result.minPrice()).isNull();
        assertThat(result.recentPrice()).isNull();
        assertThat(result.yDayAvgPrice()).isNull();
    }

    /** 거래 조건을 알 수 없는 행의 가격을 특정 조건의 가격으로 저장하지 않는다. */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"Id\":200,\"Name\":\"주문서\",\"CurrentMinPrice\":7}",
            "{\"Id\":200,\"Name\":\"주문서\",\"CurrentMinPrice\":7,\"TradeRemainCount\":null}",
    })
    void aRowWithoutATradeConditionIsNotUsedForAPerTradeItem(String row) {
        ItemFetchResult result = fetch(TRADE_ONCE, "{\"Items\":[" + row + "]}");

        assertThat(result.outcome()).isEqualTo(ItemOutcome.NO_LISTING);
        assertThat(result.minPrice()).isNull();
    }

    /** 숫자가 아닌 가격은 기본값으로 바꾸지 않고 실패시킨다. 수집기는 이 품목을 실패로 센다. */
    @Test
    void anUnreadablePriceFailsInsteadOfBecomingADefault() {
        assertThatThrownBy(() -> fetch(PLAIN, "{\"Items\":[{\"Id\":100,\"CurrentMinPrice\":\"점검 중\"}]}"))
                .isInstanceOf(RestClientException.class);
    }

    private static ItemFetchResult fetch(FetchTarget target, String response) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://lostark.test/markets/items"))
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
        ItemFetchService service = new ItemFetchService(
                new LostarkApiClient(builder, "https://lostark.test", "key"), new RetryPolicy(1, 0, millis -> { }));

        return service.fetchGroup(List.of(target), "50010", "품목", 1L, new AtomicBoolean()).join().get(0);
    }
}
