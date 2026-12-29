package com.lostark.tracker.news.service;

import com.lostark.tracker.news.client.LostarkNewsClient;
import com.lostark.tracker.news.dto.NewsDtos.NewsEvent;
import com.lostark.tracker.news.dto.NewsDtos.NewsNotice;
import com.lostark.tracker.news.dto.NewsDtos.NewsResponse;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * 소식 cache-aside와 정직성 계약을 Testcontainers Redis에서 증명한다(D-01/D-07). 외부 {@link LostarkNewsClient}는
 * {@link MockitoBean}이라 실제 {@code /news} 호출이나 API 키가 전혀 필요 없다. 픽스처 이벤트/공지로
 * {@link NewsService#refresh()}를 호출해 다음을 확인한다:
 * <ul>
 *   <li>refresh()가 스냅샷을 캐시하고 getLatest()가 이를 제공한다(events/notices/updatedAt).</li>
 *   <li>폴링이 실패하면 마지막 캐시를 그대로 유지한다(D-07 keep-on-failure).</li>
 *   <li>빈 캐시는 빈 목록 + {@code updatedAt=null}을 반환한다.</li>
 *   <li>캐시된 동안 끝난 이벤트는 서빙 시점에 걸러진다(요청 4번).</li>
 * </ul>
 *
 * <p>픽스처 날짜는 "며칠 뒤"가 아니라 일부러 아주 먼 미래나 과거로 둔다. 서빙 시점 필터는 {@code endDate}를 실제
 * KST 시계와 비교하므로, 가까운 날짜를 쓰면 픽스처가 만료되는 날 이 테스트가 깨지는 시한폭탄이 된다.
 */
@SpringBootTest
@ActiveProfiles("test")
class NewsServiceIT extends PostgresRedisContainers {

    @MockitoBean
    LostarkNewsClient client;

    @Autowired
    NewsService newsService;
    @Autowired
    RedisConnectionFactory redisConnectionFactory;

    private static final String FAR_FUTURE = "2099-12-31T06:00:00";
    private static final NewsEvent EVENT =
            new NewsEvent("이벤트A", "https://lostark.game.onstove.com/e", "2026-07-01T06:00:00",
                    FAR_FUTURE, "https://cdn-lostark.game.onstove.com/t.jpg");
    /** 오래전에 끝난 이벤트 — 실제 시각과 관계없이 서빙 시점의 진행중 필터를 절대 통과하면 안 된다. */
    private static final NewsEvent ENDED_EVENT =
            new NewsEvent("종료된 이벤트", "https://lostark.game.onstove.com/old", "2020-01-01T06:00:00",
                    "2020-02-01T06:00:00", null);
    private static final NewsNotice NOTICE =
            new NewsNotice("공지A", "https://lostark.game.onstove.com/n", "2026-07-01T15:10:18.527", "공지");

    @BeforeEach
    void flush() {
        try (RedisConnection conn = redisConnectionFactory.getConnection()) {
            conn.serverCommands().flushDb(); // 테스트 사이에 news:latest를 격리한다
        }
    }

    @Test
    void refreshCachesSnapshotAndGetLatestServesIt() {
        when(client.fetchEvents()).thenReturn(List.of(EVENT));
        when(client.fetchNotices()).thenReturn(List.of(NOTICE));

        newsService.refresh();
        NewsResponse latest = newsService.getLatest();

        assertThat(latest.events()).extracting(NewsEvent::title).containsExactly("이벤트A");
        assertThat(latest.events()).extracting(NewsEvent::endDate).containsExactly(FAR_FUTURE);
        assertThat(latest.notices()).extracting(NewsNotice::type).containsExactly("공지");
        assertThat(latest.updatedAt()).isNotNull();
    }

    /*
     * 폴링 시점 필터만으로는 막을 수 없는 6시간 구간의 구멍: 스냅샷을 캐시할 때는 진행중이었지만 그 뒤에 끝난
     * 이벤트. 캐시를 그대로 내주면 다음 폴링까지 계속 진행중으로 알리게 되므로, getLatest()가 다시 판정한다.
     */
    @Test
    void getLatestDropsEventThatEndedWhileCached() {
        when(client.fetchEvents()).thenReturn(List.of(ENDED_EVENT, EVENT));
        when(client.fetchNotices()).thenReturn(List.of(NOTICE));
        newsService.refresh();

        NewsResponse latest = newsService.getLatest();

        assertThat(latest.events()).extracting(NewsEvent::title).containsExactly("이벤트A");
        // 공지와 정직성 표시(updatedAt)는 이벤트 필터의 영향을 받지 않는다.
        assertThat(latest.notices()).hasSize(1);
        assertThat(latest.updatedAt()).isNotNull();
    }

    @Test
    void keepsLastCacheWhenPollFails() {
        // 1) 정상 스냅샷을 채운다
        when(client.fetchEvents()).thenReturn(List.of(EVENT));
        when(client.fetchNotices()).thenReturn(List.of(NOTICE));
        newsService.refresh();
        String firstUpdatedAt = newsService.getLatest().updatedAt();

        // 2) 다음 폴링이 실패한다. 캐시는 이전의 정상 스냅샷 그대로여야 한다(D-07)
        when(client.fetchEvents()).thenThrow(new IllegalStateException("simulated /news outage"));
        newsService.refresh();

        NewsResponse afterFailure = newsService.getLatest();
        assertThat(afterFailure.events()).extracting(NewsEvent::title).containsExactly("이벤트A");
        assertThat(afterFailure.updatedAt()).isEqualTo(firstUpdatedAt); // 시각을 다시 찍지 않음
    }

    @Test
    void getLatestOnColdCacheReturnsEmpty() {
        NewsResponse latest = newsService.getLatest();

        assertThat(latest.events()).isEmpty();
        assertThat(latest.notices()).isEmpty();
        assertThat(latest.updatedAt()).isNull();
    }
}