package com.lostark.tracker.lostark.client;

import com.lostark.tracker.lostark.dto.ItemDetailResponse;
import com.lostark.tracker.lostark.dto.MarketItemsResponse;
import com.lostark.tracker.lostark.error.AuthApiException;
import com.lostark.tracker.lostark.error.NonRetryableApiException;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.lostark.error.TransientApiException;
import com.lostark.tracker.market.dto.MarketSearchItem;
import com.lostark.tracker.market.dto.MarketSearchResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 운영용 클라이언트가 모든 HTTP 결과를 서로 다른 타입의 신호로 분류하고(COLL-04의 분류 부분. 재시도 조율은 plan
 * 02-03), 설정된 키를 정규화해(bearer 접두사와 모든 공백 제거, Task 0의 401 함정)
 * {@code Authorization: bearer <normalized>}로 보낸다는 것을 증명한다. Docker 없이 순수 MockRestServiceServer만
 * 쓴다.
 */
class LostarkApiClientTest {

    private static final String BASE = "https://lostark.test";
    // 앞에 "bearer "가 붙고 토큰 중간에 공백이 있는 원본 키. "abcd"로 정규화되어야 한다.
    private static final String RAW_KEY = "  bearer  ab cd  ";

    private record Fixture(LostarkApiClient client, MockRestServiceServer server) {
    }

    private Fixture fixture() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        LostarkApiClient client = new LostarkApiClient(builder, BASE, RAW_KEY);
        return new Fixture(client, server);
    }

    @Test
    void parsesSuccessfulListResponse() {
        Fixture f = fixture();
        f.server().expect(requestTo(BASE + "/markets/items"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("authorization", "bearer abcd")) // 정규화된 키
                .andRespond(withSuccess("""
                        {"PageNo":1,"PageSize":10,"TotalCount":1,
                         "Items":[{"Id":66102101,"Name":"수호석 조각","Grade":"일반",
                                   "CurrentMinPrice":1,"YDayAvgPrice":0.0,"RecentPrice":2}]}
                        """, MediaType.APPLICATION_JSON));

        MarketItemsResponse res = f.client().searchMarketItems("50010", "수호석 조각", null);

        assertThat(res.items()).hasSize(1);
        assertThat(res.items().get(0).id()).isEqualTo(66102101L);
        assertThat(res.items().get(0).name()).isEqualTo("수호석 조각");
        assertThat(res.items().get(0).currentMinPrice()).isEqualTo(1L);
        assertThat(res.items().get(0).recentPrice()).isEqualTo(2L);
        f.server().verify();
    }

    /** 거래소 화면(아바타)이 쓰는 검색. 같은 아바타가 거래 가능 횟수마다 다른 가격으로 온다(2026-12-30 실제 응답). */
    @Test
    void parsesMarketSearchRowsPerTradeRemainCount() {
        Fixture f = fixture();
        f.server().expect(requestTo(BASE + "/markets/items"))
                .andRespond(withSuccess("""
                        {"PageNo":1,"PageSize":10,"TotalCount":3,
                         "Items":[{"Id":372099041,"Name":"신비로운 영혼의 꽃","Grade":"전설","Icon":"https://cdn/x.png",
                                   "BundleCount":1,"TradeRemainCount":2,"YDayAvgPrice":0.0,"RecentPrice":15000,
                                   "CurrentMinPrice":15000},
                                  {"Id":372099041,"Name":"신비로운 영혼의 꽃","Grade":"전설","Icon":"https://cdn/x.png",
                                   "BundleCount":1,"TradeRemainCount":0,"YDayAvgPrice":0.0,"RecentPrice":0,
                                   "CurrentMinPrice":21000},
                                  {"Id":210041,"Name":"경계의 미궁 아바타 머리 상자","Grade":"영웅","Icon":"https://cdn/y.png",
                                   "BundleCount":1,"TradeRemainCount":null,"YDayAvgPrice":19.3,"RecentPrice":19,
                                   "CurrentMinPrice":19}]}
                        """, MediaType.APPLICATION_JSON));

        MarketSearchResponse res = f.client().searchMarket("21600", "바드", null, 1, "CURRENT_MIN_PRICE", "ASC");

        assertThat(res.items()).extracting(MarketSearchItem::tradeRemainCount).containsExactly(2, 0, null);
        assertThat(res.items()).extracting(MarketSearchItem::currentMinPrice).containsExactly(15000L, 21000L, 19L);
        f.server().verify();
    }

    @Test
    void parsesItemDetailTopLevelArray() {
        // 실제 GET /markets/items/{id}는 단일 {Stats:[...]} 객체가 아니라 품목 상세 객체(각각 Stats[] 포함)의
        // 최상위 배열을 반환한다(실제 API로 확인).
        Fixture f = fixture();
        f.server().expect(requestTo(BASE + "/markets/items/66102007"))
                .andExpect(method(org.springframework.http.HttpMethod.GET))
                .andExpect(header("authorization", "bearer abcd"))
                .andRespond(withSuccess("""
                        [{"Name":"운명의 파괴석 결정","TradeRemainCount":null,"BundleCount":100,
                          "Stats":[{"Date":"2026-07-07","AvgPrice":1711.4,"TradeCount":75251},
                                   {"Date":"2026-07-06","AvgPrice":1711.8,"TradeCount":167290}]}]
                        """, MediaType.APPLICATION_JSON));

        ItemDetailResponse res = f.client().getItemDetail(66102007L);

        assertThat(res.stats()).hasSize(2);
        assertThat(res.stats().get(0).date()).isEqualTo("2026-07-07");
        assertThat(res.stats().get(0).avgPrice()).isEqualTo(1711.4);
        assertThat(res.stats().get(0).tradeCount()).isEqualTo(75251L);
        f.server().verify();
    }

    @Test
    void getItemDetailPicksMostTradedArrayElement() {
        // 각인서 상세는 id 하나에 원소를 두 개 반환한다. 귀속·1회 거래 원소(Stats 모두 0)와 자유 거래 원소(실제
        // 14일 시계열)이며, [0]은 귀속 쪽이다. getItemDetail은 [0]을 쓰면 안 되고 실제 거래가 있는 원소를 골라야
        // 한다(실제 API로 확인).
        Fixture f = fixture();
        f.server().expect(requestTo(BASE + "/markets/items/65200505"))
                .andExpect(method(org.springframework.http.HttpMethod.GET))
                .andRespond(withSuccess("""
                        [{"Name":"유물 원한 각인서","TradeRemainCount":1,"BundleCount":1,
                          "Stats":[{"Date":"2026-07-07","AvgPrice":0.0,"TradeCount":0},
                                   {"Date":"2026-07-06","AvgPrice":0.0,"TradeCount":0}]},
                         {"Name":"유물 원한 각인서","TradeRemainCount":0,"BundleCount":1,
                          "Stats":[{"Date":"2026-07-07","AvgPrice":145743.1,"TradeCount":912},
                                   {"Date":"2026-07-06","AvgPrice":147007.4,"TradeCount":1267}]}]
                        """, MediaType.APPLICATION_JSON));

        ItemDetailResponse res = f.client().getItemDetail(65200505L);

        // 귀속 원소 [0]이 아니라 거래된 원소([1])가 선택된다.
        assertThat(res.stats()).hasSize(2);
        assertThat(res.stats().get(0).avgPrice()).isEqualTo(145743.1);
        assertThat(res.stats().get(0).tradeCount()).isEqualTo(912L);
        assertThat(res.stats().get(1).avgPrice()).isEqualTo(147007.4);
        f.server().verify();
    }

    @Test
    void itemDetailEmptyArrayYieldsEmptyStats() {
        // 결과 없는 상세(빈 최상위 배열)는 오류를 내지 않고 빈 Stats를 반환해야 한다.
        Fixture f = fixture();
        f.server().expect(requestTo(BASE + "/markets/items/999"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(f.client().getItemDetail(999L).stats()).isEmpty();
        f.server().verify();
    }

    @Test
    void classifies401AsFatalAuth() {
        Fixture f = fixture();
        f.server().expect(requestTo(BASE + "/markets/items"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> f.client().searchMarketItems("50010", "x", null))
                .isInstanceOf(AuthApiException.class);
    }

    @Test
    void classifies403AsFatalAuth() {
        Fixture f = fixture();
        f.server().expect(requestTo(BASE + "/markets/items"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> f.client().searchMarketItems("50010", "x", null))
                .isInstanceOf(AuthApiException.class);
    }

    @Test
    void classifies429AsRateLimited() {
        Fixture f = fixture();
        f.server().expect(requestTo(BASE + "/markets/items"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThatThrownBy(() -> f.client().searchMarketItems("50010", "x", null))
                .isInstanceOf(RateLimitedApiException.class);
    }

    @Test
    void classifies503AsTransient() {
        Fixture f = fixture();
        f.server().expect(requestTo(BASE + "/markets/items"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> f.client().searchMarketItems("50010", "x", null))
                .isInstanceOf(TransientApiException.class);
    }

    @Test
    void classifiesOther4xxAsNonRetryable() {
        Fixture f = fixture();
        f.server().expect(requestTo(BASE + "/markets/items"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> f.client().searchMarketItems("50010", "x", null))
                .isInstanceOf(NonRetryableApiException.class);
    }
}
