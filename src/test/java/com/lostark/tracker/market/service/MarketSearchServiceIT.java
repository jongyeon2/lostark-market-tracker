package com.lostark.tracker.market.service;

import com.lostark.tracker.common.web.error.InvalidRequestException;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.lostark.ratelimit.RedisTokenBucket;
import com.lostark.tracker.market.dto.MarketSearchItem;
import com.lostark.tracker.market.dto.MarketSearchResponse;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 거래소 검색 서빙 계약을 Testcontainers Redis에서 증명한다. {@link LostarkApiClient}는 {@link MockitoBean}이라
 * 실제 거래소 호출이나 API 키가 필요 없다.
 *
 * <p>핵심 테스트: (1) 정렬/방향 화이트리스트. 업스트림 API는 모르는 Sort를 무시하고 200을 주므로, 여기서 검증해야
 * "정렬했는데 안 바뀐다"가 생길 수 없다. (2) 캐시가 실제로 호출을 막는다. 검색은 수집기의 공용 버킷에서 토큰을
 * 쓰므로 Core Value에 관한 보장이다. (3) 제한되면 API를 호출하지 않고 양보한다.
 */
@SpringBootTest
@ActiveProfiles("test")
class MarketSearchServiceIT extends PostgresRedisContainers {

    @MockitoBean
    LostarkApiClient client;
    @MockitoBean
    RedisTokenBucket rateLimiter;

    @Autowired
    MarketSearchService service;
    @Autowired
    RedisConnectionFactory redisConnectionFactory;

    private static MarketSearchResponse oneItem(long price) {
        return new MarketSearchResponse(1, 10, 1, List.of(
                new MarketSearchItem(1L, "테스트 아바타", "영웅", "https://cdn/x.png", price, price + 1, 1.0)));
    }

    @BeforeEach
    void reset() {
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            connection.serverCommands().flushAll();
        }
        when(rateLimiter.tryAcquire()).thenReturn(true);
    }

    @Test
    void mapsFrontendVocabularyToUpstreamSortAndCondition() {
        when(client.searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString()))
                .thenReturn(oneItem(1000L));

        service.search("100000", null, "숨결", 1, "min_price", "asc");

        ArgumentCaptor<String> sort = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> dir = ArgumentCaptor.forClass(String.class);
        verify(client).searchMarket(eq("100000"), any(), eq("숨결"), eq(1), sort.capture(), dir.capture());
        assertThat(sort.getValue()).isEqualTo("CURRENT_MIN_PRICE");
        assertThat(dir.getValue()).isEqualTo("ASC");
    }

    @Test
    void recentPriceDescMapsToUpstreamRecentPriceDesc() {
        when(client.searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString()))
                .thenReturn(oneItem(1000L));

        service.search("20000", "바드", null, 2, "recent_price", "desc");

        verify(client).searchMarket(eq("20000"), eq("바드"), any(), eq(2), eq("RECENT_PRICE"), eq("DESC"));
    }

    /**
     * 업스트림은 모르는 Sort를 무시하고 200을 준다. 그러므로 검증되지 않은 값은 여기서 무동작이 아니라 400이어야
     * 한다.
     */
    @Test
    void unknownSortIsRejectedAndNeverReachesTheApi() {
        assertThatThrownBy(() -> service.search("100000", null, null, 1, "GRADE", "asc"))
                .isInstanceOf(InvalidRequestException.class);
        verify(client, never()).searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString());
    }

    @Test
    void unknownDirectionIsRejected() {
        assertThatThrownBy(() -> service.search("100000", null, null, 1, "min_price", "sideways"))
                .isInstanceOf(InvalidRequestException.class);
        verify(client, never()).searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString());
    }

    @Test
    void pageBelowOneIsRejected() {
        assertThatThrownBy(() -> service.search("100000", null, null, 0, "min_price", "asc"))
                .isInstanceOf(InvalidRequestException.class);
    }

    /** Core Value 가드: 같은 검색을 두 번 하면 두 번째는 캐시 히트이고 API를 한 번도 호출하지 않는다. */
    @Test
    void cacheHitIssuesZeroApiCalls() {
        when(client.searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString()))
                .thenReturn(oneItem(500L));

        service.search("100000", null, "숨결", 1, "min_price", "asc");
        service.search("100000", null, "숨결", 1, "min_price", "asc");

        verify(client, times(1)).searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString());
    }

    /** 페이지가 다르면 캐시 키도 다르다. 1페이지의 행을 내주지 않고 API까지 가야 한다. */
    @Test
    void differentPageIsADifferentCacheKey() {
        when(client.searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString()))
                .thenReturn(oneItem(500L));

        service.search("100000", null, "숨결", 1, "min_price", "asc");
        service.search("100000", null, "숨결", 2, "min_price", "asc");

        verify(client, times(2)).searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString());
    }

    /** 공용 버킷 제한: API를 호출하지 않고 양보한다(수집기와 경쟁해 실제 429를 내지 않는다). */
    @Test
    void throttledSearchDoesNotCallTheApi() {
        when(rateLimiter.tryAcquire()).thenReturn(false);

        assertThatThrownBy(() -> service.search("100000", null, null, 1, "min_price", "asc"))
                .isInstanceOf(RateLimitedApiException.class);
        verify(client, never()).searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString());
    }

    // --- 모험의 서 전량 (getAdventureAll) ---------------------------------------------------------
    // 대륙별 화면에는 한 대륙의 품목이 필요한데 모든 페이지에 흩어져 있으므로, 카테고리 전체를 돌아 캐시한다.
    // 그래서 페이지 반복이 반드시 끝나는 것이 매우 중요하다. 페이지마다 공용 버킷 토큰을 하나씩 쓰므로, 멈추지 않는
    // 반복은 수집기의 예산을 바닥낸다.

    /** 전체가 {@code totalCount}개인 카테고리에서 {@code from}부터 시작하는 {@code size}행짜리 페이지. */
    private static MarketSearchResponse page(int from, int size, int totalCount) {
        List<MarketSearchItem> rows = java.util.stream.IntStream.range(from, from + size)
                .mapToObj(i -> new MarketSearchItem((long) i, "수집품" + i, "일반", "https://cdn/x.png",
                        100L + i, 101L + i, 1.0))
                .toList();
        return new MarketSearchResponse(1, 10, totalCount, rows);
    }

    /** 모든 페이지를 돌며 이어 붙인다. 1페이지만이 아니라 카테고리 전체가 돌아온다. */
    @Test
    void adventureAllWalksEveryPageUntilTotalCountIsReached() {
        when(client.searchMarket(anyString(), any(), any(), eq(1), anyString(), anyString()))
                .thenReturn(page(0, 10, 25));
        when(client.searchMarket(anyString(), any(), any(), eq(2), anyString(), anyString()))
                .thenReturn(page(10, 10, 25));
        when(client.searchMarket(anyString(), any(), any(), eq(3), anyString(), anyString()))
                .thenReturn(page(20, 5, 25));

        MarketSearchResponse all = service.getAdventureAll();

        assertThat(all.items()).hasSize(25);
        assertThat(all.totalCount()).isEqualTo(25);
        verify(client, times(3)).searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString());
    }

    /**
     * Core Value 가드이자 10분 TTL을 두는 이유: 미스 한 번에 약 14회 호출이 들므로 두 번째 요청은 호출이 0회여야 한다.
     * 대륙을 둘러보는 만큼 API 호출이 늘면 안 된다.
     */
    @Test
    void adventureAllSecondCallIsFullyCached() {
        when(client.searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString()))
                .thenReturn(page(0, 3, 3));

        service.getAdventureAll();
        service.getAdventureAll();

        verify(client, times(1)).searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString());
    }

    /**
     * 종료 가드. 업스트림이 도달할 수 없는 totalCount를 알려 주면(여기서는 항상 10행을 주면서 9999라고 주장),
     * 반복은 ADVENTURE_MAX_PAGES에서 멈춰야 한다. 그러지 않으면 영원히 돌며 호출마다 수집기의 토큰 예산을 바닥낸다.
     */
    @Test
    void adventureAllStopsAtMaxPagesWhenTotalCountIsUnreachable() {
        when(client.searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString()))
                .thenReturn(page(0, 10, 9999));

        MarketSearchResponse all = service.getAdventureAll();

        assertThat(all.items()).hasSize(10 * MarketSearchService.ADVENTURE_MAX_PAGES);
        verify(client, times(MarketSearchService.ADVENTURE_MAX_PAGES))
                .searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString());
    }

    /** 빈 페이지도 반복을 끝낸다. 그러지 않으면 짧은 카테고리가 50페이지 상한을 모두 써 버린다. */
    @Test
    void adventureAllStopsOnAnEmptyPage() {
        when(client.searchMarket(anyString(), any(), any(), eq(1), anyString(), anyString()))
                .thenReturn(page(0, 10, 9999));
        when(client.searchMarket(anyString(), any(), any(), eq(2), anyString(), anyString()))
                .thenReturn(new MarketSearchResponse(2, 10, 9999, List.of()));

        MarketSearchResponse all = service.getAdventureAll();

        assertThat(all.items()).hasSize(10);
        verify(client, times(2)).searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString());
    }

    /**
     * 반복 도중에 버킷이 바닥날 수 있다(한 번에 14토큰은 많다). 계속 쓰지 않고 요청을 실패시킨다. Core Value가 요청
     * 시점 검색보다 우선이다. 일부만 모은 결과는 캐시하지 않는다.
     */
    @Test
    void adventureAllYieldsWhenTheBucketRunsDryMidWalk() {
        when(rateLimiter.tryAcquire()).thenReturn(true, true, false);
        when(client.searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString()))
                .thenReturn(page(0, 10, 9999));

        assertThatThrownBy(() -> service.getAdventureAll())
                .isInstanceOf(RateLimitedApiException.class);
        verify(client, times(2)).searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString());
    }
}
