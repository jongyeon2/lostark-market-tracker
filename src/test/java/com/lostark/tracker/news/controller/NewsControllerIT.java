package com.lostark.tracker.news.controller;

import com.lostark.tracker.news.client.LostarkNewsClient;
import com.lostark.tracker.news.dto.NewsDtos.NewsEvent;
import com.lostark.tracker.news.dto.NewsDtos.NewsNotice;
import com.lostark.tracker.news.dto.NewsDtos.NewsResponse;
import com.lostark.tracker.news.service.NewsService;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * {@code GET /api/news} 공개 조회 계약을 처음부터 끝까지 증명한다(D-02/D-07). 외부 {@link LostarkNewsClient}는
 * mock이고(실제 호출·키 없음), {@link NewsService#refresh()}로 캐시를 채운 뒤 HTTP로 엔드포인트를 확인한다:
 * <ul>
 *   <li>200 + camelCase {events, notices, updatedAt} JSON(프론트 계약, 17.2-03).</li>
 *   <li>관리자 비밀값 없이 공개 접근(/api/admin/**만 게이트가 있다).</li>
 *   <li>빈 캐시 -> 빈 배열 + updatedAt=null인 200(정직한 빈 상태, D-07).</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class NewsControllerIT extends PostgresRedisContainers {

    @MockitoBean
    LostarkNewsClient client;

    @Autowired
    NewsService newsService;
    @Autowired
    TestRestTemplate rest;
    @Autowired
    RedisConnectionFactory redisConnectionFactory;

    /*
      진행 기간은 실행 시각 기준으로 만든다 — 하드코딩하면 안 된다.

      원래 "2026-07-01 ~ 2026-07-20"으로 박혀 있었고, 2026-07-20 06:00 KST를 지나는 순간 무관한 커밋의
      빌드가 빨갛게 됐다. NewsService는 서빙할 때마다 isOngoingAt(nowKst)로 종료된 이벤트를 걸러내므로
      (그게 이 기능의 사양이다) 고정 날짜는 반드시 만료된다. 날짜를 뒤로 미루는 건 폭탄의 타이머를
      다시 감는 것일 뿐이라 상대 시각으로 바꾼다.

      zone은 프로덕션 필터와 같은 KST여야 한다 — endDate가 KST 벽시계 문자열이기 때문(LostarkNewsClient).
    */
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final NewsEvent EVENT =
            new NewsEvent("이벤트A", "https://lostark.game.onstove.com/e",
                    LocalDateTime.now(KST).minusDays(1).toString(),
                    LocalDateTime.now(KST).plusDays(1).toString(),
                    "https://cdn-lostark.game.onstove.com/t.jpg");
    private static final NewsNotice NOTICE =
            new NewsNotice("공지A", "https://lostark.game.onstove.com/n", "2026-07-01T15:10:18.527", "공지");

    @BeforeEach
    void flush() {
        try (RedisConnection conn = redisConnectionFactory.getConnection()) {
            conn.serverCommands().flushDb();
        }
    }

    @Test
    void getNewsReturnsCachedSnapshotAsCamelCaseJson() {
        when(client.fetchEvents()).thenReturn(List.of(EVENT));
        when(client.fetchNotices()).thenReturn(List.of(NOTICE));
        newsService.refresh();

        ResponseEntity<String> resp = rest.getForEntity("/api/news", String.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).contains("\"events\"", "\"notices\"", "\"updatedAt\"");
        // 프론트 NewsPanel이 쓰는 camelCase 필드 계약(17.2-03).
        assertThat(resp.getBody()).contains("\"title\":", "\"link\":", "\"startDate\":", "\"endDate\":");
        assertThat(resp.getBody()).contains("\"date\":", "\"type\":");
    }

    @Test
    void getNewsIsPublicWithoutAdminSecret() {
        // X-Admin-Secret 헤더 없음. 공개 조회는 그래도 (401이 아니라) 200이어야 한다.
        ResponseEntity<NewsResponse> resp = rest.getForEntity("/api/news", NewsResponse.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void getNewsOnColdCacheReturnsEmptyArrays() {
        ResponseEntity<NewsResponse> resp = rest.getForEntity("/api/news", NewsResponse.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().events()).isEmpty();
        assertThat(resp.getBody().notices()).isEmpty();
        assertThat(resp.getBody().updatedAt()).isNull();
    }
}