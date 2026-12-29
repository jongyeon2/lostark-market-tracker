package com.lostark.tracker.news.service;

import com.lostark.tracker.news.client.LostarkNewsClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lostark.tracker.news.dto.NewsDtos.NewsEvent;
import com.lostark.tracker.news.dto.NewsDtos.NewsResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 소식 패널용 Redis 캐시 서빙 계층(D-01/D-02/D-07). JSON 스냅샷 하나를 {@code news:latest}(TTL 12시간)에 둔다.
 * Redis 캐시에만 있고 PostgreSQL에는 저장하지 않는다(소식은 휘발성 표시 데이터다). {@link #refresh()}는 두
 * {@code /news} 엔드포인트를 조회해 성공했을 때만 스냅샷을 덮어쓴다. HTTP·파싱 실패 시에는 마지막 캐시와
 * {@code updatedAt}을 그대로 두므로, 조회 경로는 패널을 비우지 않고 마지막 정상 스냅샷을 계속 제공한다(D-07,
 * 정직성). {@link #getLatest()}는 그 스냅샷을 제공하고, 캐시가 비었거나 만료됐으면 빈
 * 응답({@code updatedAt=null})을 줘서 패널이 빈 상태를 정직하게 보여 준다. 최신가 캐시와 독립적이다. 키와
 * {@link StringRedisTemplate} 사용이 별개이고 공유 상태가 없다(D-06).
 */
@Service
public class NewsService {

    private static final Logger log = LoggerFactory.getLogger(NewsService.class);

    static final String CACHE_KEY = "news:latest";
    /** 고정 12시간 TTL은 최후의 안전장치다. 6시간 폴러가 그 안에 충분히 갱신한다(D-01). */
    static final Duration CACHE_TTL = Duration.ofHours(12);

    /** 진행중 판정 시간대 — 이벤트 {@code endDate}가 KST 벽시계 문자열이므로 "지금"도 KST여야 한다. */
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final LostarkNewsClient client;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public NewsService(LostarkNewsClient client, StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.client = client;
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    /**
     * {@code /news/events} + {@code /news/notices}를 조회해 성공하면 {@code news:latest}를 덮어쓴다. 실패하면
     * 캐시를 그대로 두고(keep-on-failure) 경고만 남긴다. API 키나 비밀값은 로그에 담지 않는다(D-06/D-07).
     */
    public void refresh() {
        try {
            NewsResponse snapshot = new NewsResponse(
                    client.fetchEvents(), client.fetchNotices(), Instant.now().toString());
            redis.opsForValue().set(CACHE_KEY, objectMapper.writeValueAsString(snapshot), CACHE_TTL);
        } catch (Exception e) {
            // keep-on-failure: 마지막 정상 캐시를 절대 덮어쓰지 않는다. 클래스 이름만 기록한다(키·비밀값 유출
            // 방지).
            log.warn("news refresh failed ({}) — keeping last cache", e.getClass().getSimpleName());
        }
    }

    /**
     * 마지막으로 캐시된 스냅샷을 제공하되, 다시 걸러 진행중 이벤트만 내보낸다. 미스(비었거나 만료된 캐시)나 Redis
     * 오류(fail-open)에는 빈 목록 + {@code updatedAt=null}을 반환해 패널이 빈 상태를 정직하게 그리게 한다(D-07).
     *
     * <p>서빙 시점의 만료 필터는 폴링 시점 필터({@link LostarkNewsClient#fetchEvents()}) 위에 둔 안전망이다.
     * 스냅샷은 최대 {@link #CACHE_TTL} 동안 캐시되고 6시간마다 갱신되므로, 캐시할 때 진행 중이던 이벤트가 다음 폴링
     * 훨씬 전에 끝날 수 있다. 이 필터가 없으면 패널이 최대 6시간 동안 계속 진행중으로 알린다. 다시 폴링하지 않고
     * 여기서 거르면 비용이 없고 keep-on-failure 보장도 건드리지 않는다. 캐시된 JSON 자체는 그대로 둔다.
     */
    public NewsResponse getLatest() {
        try {
            String json = redis.opsForValue().get(CACHE_KEY);
            if (json == null || json.isBlank()) {
                return empty();
            }
            NewsResponse cached = objectMapper.readValue(json, NewsResponse.class);
            LocalDateTime nowKst = LocalDateTime.now(KST);
            List<NewsEvent> ongoing = cached.events().stream()
                    .filter(e -> e.isOngoingAt(nowKst))
                    .toList();
            return new NewsResponse(ongoing, cached.notices(), cached.updatedAt());
        } catch (Exception e) {
            log.debug("news cache read failed ({}) — serving empty", e.getClass().getSimpleName());
            return empty();
        }
    }

    private static NewsResponse empty() {
        return new NewsResponse(List.of(), List.of(), null);
    }
}