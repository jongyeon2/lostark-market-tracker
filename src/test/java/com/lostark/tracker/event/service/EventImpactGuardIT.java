package com.lostark.tracker.event.service;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.dto.EventImpactItem;
import com.lostark.tracker.event.dto.EventImpactResponse;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 05-01의 이벤트 영향 지표 위에 얹은 IMPACT-02 데이터 품질 가드를 고정한다(D-02/D-03/D-04/D-05). 기간은 일부러
 * 넉넉하게(24시간) 잡아, 데이터가 적거나 오래된 사례가 기간 경계가 아니라 이벤트와 기준점 사이의 거리에 관한 것이
 * 되게 한다:
 *
 * <ul>
 *   <li>충분성(D-02): 기간 내 스냅샷이 하나도 없는 쪽이 있으면 -> insufficient_data, 그 기준점은 null.</li>
 *   <li>신선도(D-03/D-04): 기준점이 이벤트에서 30분을 넘으면(&gt;30min) -> insufficient_data, change_rate
 *   없음.</li>
 *   <li>구분되는 두 이유(D-05): 있지만 오래된 기준점은 시각을 그대로 알리고(non-null), 데이터가 없는 쪽은 null을
 *   알린다. "오래된 데이터"와 "데이터 없음"의 차이다.</li>
 *   <li>30분 경계는 포함이다: 정확히 30분은 신선, 30분+1초는 오래됨(D-03).</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class EventImpactGuardIT extends PostgresRedisContainers {

    // 2026-06-22 00:00 KST == 2026-06-21T15:00:00Z (9시간 오차 경계 가드).
    private static final OffsetDateTime E = OffsetDateTime.parse("2026-06-21T15:00:00Z");

    @Autowired
    TestRestTemplate rest;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
        gameEventRepository.deleteAll();
    }

    @Test
    void preOnlyWindowIsInsufficientWithNullPostAnchor() {
        TrackedItem item = saveItem();
        saveEvent(E);
        saveSnap(item, E.minusMinutes(10), 1000L); // pre만 있음. E 시점이나 이후에는 없음

        EventImpactItem event = single(item);

        assertThat(event.status()).isEqualTo("insufficient_data");
        assertThat(event.preAnchorAt()).isNotNull();
        assertThat(event.preAnchorAt().toInstant()).isEqualTo(E.minusMinutes(10).toInstant());
        assertThat(event.postAnchorAt()).isNull(); // 데이터 없는 쪽 -> null (D-05 "데이터 없음")
        assertThat(event.changeRate()).isNull();
    }

    @Test
    void postOnlyWindowIsInsufficientWithNullPreAnchor() {
        TrackedItem item = saveItem();
        saveEvent(E);
        saveSnap(item, E.minusDays(3), 900L);     // 전부터 시세가 있던 품목이지만 기간 밖이라 기준점이 아니다
        saveSnap(item, E.plusMinutes(10), 1200L); // 기간 안에는 post만 있음

        EventImpactItem event = single(item);

        assertThat(event.status()).isEqualTo("insufficient_data");
        assertThat(event.postAnchorAt()).isNotNull();
        assertThat(event.postAnchorAt().toInstant()).isEqualTo(E.plusMinutes(10).toInstant());
        assertThat(event.preAnchorAt()).isNull();
        assertThat(event.changeRate()).isNull();
    }

    @Test
    void stalePreAnchorIsInsufficientButReportsTheAnchorTime() {
        TrackedItem item = saveItem();
        saveEvent(E);
        saveSnap(item, E.minusMinutes(45), 1000L); // 기간 안이지만 오래됨(>30min)
        saveSnap(item, E.plusMinutes(10), 1200L);  // post는 신선함

        EventImpactItem event = single(item);

        assertThat(event.status()).isEqualTo("insufficient_data");
        // D-05: 오래됨 != 없음. 찾은 기준점 시각은 그대로 알린다(non-null).
        assertThat(event.preAnchorAt()).isNotNull();
        assertThat(event.preAnchorAt().toInstant()).isEqualTo(E.minusMinutes(45).toInstant());
        assertThat(event.changeRate()).isNull();
    }

    @Test
    void stalePostAnchorIsInsufficientButReportsTheAnchorTime() {
        TrackedItem item = saveItem();
        saveEvent(E);
        saveSnap(item, E.minusMinutes(10), 1000L); // pre는 신선함
        saveSnap(item, E.plusMinutes(45), 1200L);  // 기간 안이지만 오래됨

        EventImpactItem event = single(item);

        assertThat(event.status()).isEqualTo("insufficient_data");
        assertThat(event.postAnchorAt()).isNotNull();
        assertThat(event.postAnchorAt().toInstant()).isEqualTo(E.plusMinutes(45).toInstant());
        assertThat(event.changeRate()).isNull();
    }

    @Test
    void anchorsExactlyThirtyMinutesAreFreshAndComputeChangeRate() {
        TrackedItem item = saveItem();
        saveEvent(E);
        saveSnap(item, E.minusMinutes(30), 1000L); // 정확히 30분 -> 경계 포함, 신선함
        saveSnap(item, E.plusMinutes(30), 1200L);

        EventImpactItem event = single(item);

        assertThat(event.status()).isEqualTo("ok");
        assertThat(event.changeRate()).isEqualByComparingTo("0.2"); // 1200/1000 - 1
    }

    @Test
    void anchorOneSecondPastThirtyMinutesIsStale() {
        TrackedItem item = saveItem();
        saveEvent(E);
        saveSnap(item, E.minusMinutes(30).minusSeconds(1), 1000L); // 30분+1초 -> 오래됨
        saveSnap(item, E.plusMinutes(10), 1200L);                  // post는 신선함

        EventImpactItem event = single(item);

        assertThat(event.status()).isEqualTo("insufficient_data");
        assertThat(event.preAnchorAt()).isNotNull(); // 시각을 알림(데이터 없음이 아니라 오래됨)
        assertThat(event.changeRate()).isNull();
    }

    private EventImpactItem single(TrackedItem item) {
        ResponseEntity<EventImpactResponse> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window={w}", EventImpactResponse.class, item.getId(), 24);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().events()).hasSize(1);
        return resp.getBody().events().get(0);
    }

    private TrackedItem saveItem() {
        return trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
    }

    private void saveEvent(OffsetDateTime occurredAt) {
        gameEventRepository.save(new GameEvent(EventType.MAJOR_UPDATE, "이벤트", occurredAt, null));
    }

    private void saveSnap(TrackedItem item, OffsetDateTime collectedAt, Long minPrice) {
        priceSnapshotRepository.save(new PriceSnapshot(item, collectedAt, minPrice, collectedAt));
    }
}
