package com.lostark.tracker.price.service;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.price.service.WindowQueryService.WindowResult;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 4A 공용 기간 쿼리(D-06)를 Testcontainers에서 증명한다: 스냅샷과 이벤트 모두 양 끝을 포함하는 UTC
 * 경계({@code from}과 {@code to}는 포함, 바로 바깥은 제외), 스냅샷 오름차순, 품목별 스냅샷 범위. Phase 5 이벤트
 * 영향이 바로 이 의미를 재사용하므로 여기서 고정한다.
 */
@SpringBootTest
class WindowQueryServiceIT extends PostgresRedisContainers {

    @Autowired
    WindowQueryService windowQueryService;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;

    // 2026-06-22 00:00 KST == 2026-06-21T15:00:00Z (9시간 오차 경계). 3시간짜리 기간이다.
    private static final OffsetDateTime FROM = OffsetDateTime.parse("2026-06-21T15:00:00Z");
    private static final OffsetDateTime TO = OffsetDateTime.parse("2026-06-21T18:00:00Z");

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        gameEventRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    @Test
    void fetchWindowReturnsInclusiveAscendingSnapshotsAndOverlappingEvents() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
        TrackedItem other = trackedItemRepository.save(new TrackedItem("1002", "itemB", "50010"));

        // 삽입 순서가 아니라 ORDER BY collected_at ASC임을 증명하려고 스냅샷을 순서를 섞어 삽입한다.
        snap(item, TO, 40);                                          // `to` 경계 -> 포함
        snap(item, FROM, 20);                                        // `from` 경계 -> 포함
        snap(item, OffsetDateTime.parse("2026-06-21T16:30:00Z"), 30);// 중간 -> 포함
        snap(item, OffsetDateTime.parse("2026-06-21T14:59:00Z"), 10);// `from` 이전 -> 제외
        snap(item, OffsetDateTime.parse("2026-06-21T18:01:00Z"), 50);// `to` 이후 -> 제외
        snap(other, OffsetDateTime.parse("2026-06-21T16:00:00Z"), 99); // 다른 품목 -> 제외

        // 이벤트: from 경계 / 중간 / to 경계는 포함, 바로 바깥은 제외(양 끝 포함, D-05).
        evt(OffsetDateTime.parse("2026-06-21T14:59:00Z"), "before");
        evt(FROM, "onFrom");
        evt(OffsetDateTime.parse("2026-06-21T16:30:00Z"), "mid");
        evt(TO, "onTo");
        evt(OffsetDateTime.parse("2026-06-21T18:01:00Z"), "after");

        WindowResult result = windowQueryService.fetchWindow(item.getId(), FROM, TO);

        // min_price가 오름차순이면 collected_at도 오름차순이라는 증명이다(시간순으로 20<30<40을 시드).
        assertThat(result.snapshots())
                .extracting(PriceSnapshot::getMinPrice)
                .containsExactly(20L, 30L, 40L);
        assertThat(result.snapshots())
                .extracting(s -> s.getCollectedAt().toInstant())
                .isSorted();
        assertThat(result.events())
                .extracting(GameEvent::getTitle)
                .containsExactlyInAnyOrder("onFrom", "mid", "onTo");
    }

    private void snap(TrackedItem item, OffsetDateTime collectedAt, long minPrice) {
        priceSnapshotRepository.save(new PriceSnapshot(item, collectedAt, minPrice, collectedAt));
    }

    private void evt(OffsetDateTime occurredAt, String title) {
        gameEventRepository.save(new GameEvent(EventType.LOA_ON, title, occurredAt, null));
    }
}
