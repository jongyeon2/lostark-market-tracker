package com.lostark.tracker.price.controller;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.dto.TimelineResponse;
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

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code GET /api/items/{id}/prices?from=&to=}를 Testcontainers에서 처음부터 끝까지 증명한다(API-03, Success
 * Criterion 3): 서로 다른 두 배열(D-04), {@code to} 경계의 이벤트는 포함하고 {@code to} 직후 이벤트는 제외(D-05),
 * 오름차순 스냅샷, 9시간 밀림 없이 왕복하는 UTC 경계(D-11), 품목이 없으면 404, 유효하지만 비어 있는 기간은 빈
 * 배열을 담은 200(D-13의 빈 범위 부분).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class TimelinePricesIT extends PostgresRedisContainers {

    @Autowired
    TestRestTemplate rest;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;

    // 2026-06-22 00:00 KST == 2026-06-21T15:00:00Z. 3시간짜리 기간이다.
    private static final OffsetDateTime FROM = OffsetDateTime.parse("2026-06-21T15:00:00Z");
    private static final OffsetDateTime TO = OffsetDateTime.parse("2026-06-21T18:00:00Z");

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        gameEventRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    @Test
    void timelineReturnsTwoArraysWithInclusiveOverlapAndAscendingSnapshots() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
        // 오름차순 출력을 증명하려고 순서를 섞어 삽입한다.
        snap(item, TO, 40);
        snap(item, FROM, 20);
        snap(item, OffsetDateTime.parse("2026-06-21T16:30:00Z"), 30);
        snap(item, OffsetDateTime.parse("2026-06-21T18:01:00Z"), 50); // 기간 밖 -> 제외
        // 정확히 `to`인 이벤트는 포함, `to` 직후 이벤트는 제외(경계 포함, D-05).
        evt(TO, "onTo");
        evt(OffsetDateTime.parse("2026-06-21T18:01:00Z"), "after");

        ResponseEntity<TimelineResponse> resp = getTimeline(item.getId(), FROM, TO);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        TimelineResponse body = resp.getBody();
        assertThat(body).isNotNull();
        // 스냅샷: 기간 안의 것만, collected_at 오름차순(20 -> 30 -> 40).
        assertThat(body.snapshots()).extracting(p -> p.minPrice()).containsExactly(20L, 30L, 40L);
        // `from` 경계의 스냅샷이 같은 UTC 시각 그대로 왕복한다(9시간 오차 가드, D-11).
        assertThat(body.snapshots().get(0).collectedAt().toInstant()).isEqualTo(FROM.toInstant());
        // 이벤트: 독립된 배열이며 `to`는 포함, 직후는 제외.
        assertThat(body.events()).extracting(e -> e.title()).containsExactly("onTo");
        assertThat(body.events().get(0).occurredAt().toInstant()).isEqualTo(TO.toInstant());
    }

    @Test
    void missingItemReturns404() {
        ResponseEntity<String> resp = rest.getForEntity(
                "/api/items/{id}/prices?from={from}&to={to}", String.class,
                999999L, FROM.toString(), TO.toString());

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resp.getBody()).contains("\"status\":404");
    }

    @Test
    void validButEmptyWindowReturns200WithEmptyArrays() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
        // 품목은 있지만 기간 안에도 밖에도 스냅샷/이벤트가 없다.

        ResponseEntity<TimelineResponse> resp = getTimeline(item.getId(), FROM, TO);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().snapshots()).isEmpty();
        assertThat(resp.getBody().events()).isEmpty();
    }

    private ResponseEntity<TimelineResponse> getTimeline(long itemId, OffsetDateTime from, OffsetDateTime to) {
        return rest.getForEntity(
                "/api/items/{id}/prices?from={from}&to={to}", TimelineResponse.class,
                itemId, from.toString(), to.toString());
    }

    private void snap(TrackedItem item, OffsetDateTime collectedAt, long minPrice) {
        priceSnapshotRepository.save(new PriceSnapshot(item, collectedAt, minPrice, collectedAt));
    }

    private void evt(OffsetDateTime occurredAt, String title) {
        gameEventRepository.save(new GameEvent(EventType.MAJOR_UPDATE, title, occurredAt, null));
    }
}
