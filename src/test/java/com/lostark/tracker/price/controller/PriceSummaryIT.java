package com.lostark.tracker.price.controller;

import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.dto.PriceSummaryResponse;
import com.lostark.tracker.price.dto.SnapshotPoint;
import com.lostark.tracker.price.repository.ItemDailyStatRepository;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

/** 시세 표의 값(지금 가격, 24시간 전 대비, 최근 7일)을 실제 DB에서 확인한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class PriceSummaryIT extends PostgresRedisContainers {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-30T07:39:00Z");

    @Autowired
    TestRestTemplate rest;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    ItemDailyStatRepository itemDailyStatRepository;

    @BeforeEach
    void clean() {
        itemDailyStatRepository.deleteAll();
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    @Test
    void comparesTheLatestPriceWithTheOneFrom24HoursAgo() {
        TrackedItem item = saveItem("1001");
        snap(item, NOW, 120L);
        snap(item, NOW.minusMinutes(10), 999L);
        snap(item, NOW.minusHours(24), 100L);
        snap(item, NOW.minusHours(24).plusMinutes(10), 999L);

        PriceSummaryResponse summary = only();

        assertThat(summary.itemId()).isEqualTo(item.getId());
        assertThat(summary.minPrice()).isEqualTo(120L);
        assertThat(summary.collectedAt().toInstant()).isEqualTo(NOW.toInstant());
        assertThat(summary.dayAgoPrice()).isEqualTo(100L);
        assertThat(summary.changeRate()).isEqualByComparingTo("0.2");
    }

    @Test
    void trendHasOnePointPerDayFromSevenDaysAgoToNow() {
        TrackedItem item = saveItem("1001");
        for (int day = 0; day <= 9; day++) {
            snap(item, NOW.minusDays(day), 100L + day);
            snap(item, NOW.minusDays(day).minusHours(5), 999L);
        }

        List<SnapshotPoint> trend = only().trend();

        assertThat(trend).extracting(SnapshotPoint::minPrice)
                .containsExactly(107L, 106L, 105L, 104L, 103L, 102L, 101L, 100L);
        assertThat(trend.getFirst().collectedAt().toInstant()).isEqualTo(NOW.minusDays(7).toInstant());
    }

    /** 수요일 점검처럼 24시간 전에 모은 값이 없으면 점검 직전 가격과 비교한다. */
    @Test
    void usesTheLastPriceBeforeAMaintenanceGap() {
        TrackedItem item = saveItem("1001");
        snap(item, NOW, 110L);
        snap(item, NOW.minusHours(24).minusHours(4), 100L);

        assertThat(only().dayAgoPrice()).isEqualTo(100L);
    }

    /** 너무 오래된 가격을 "24시간 전"이라고 하지 않는다. */
    @Test
    void leavesTheChangeEmptyWhenTheGapIsTooLong() {
        TrackedItem item = saveItem("1001");
        snap(item, NOW, 110L);
        snap(item, NOW.minusHours(24).minusHours(6), 100L);

        PriceSummaryResponse summary = only();

        assertThat(summary.minPrice()).isEqualTo(110L);
        assertThat(summary.dayAgoPrice()).isNull();
        assertThat(summary.changeRate()).isNull();
        assertThat(summary.trend()).hasSize(1);
    }

    @Test
    void ignoresRecordsWithoutAPrice() {
        TrackedItem item = saveItem("1001");
        snap(item, NOW.plusMinutes(20), null);
        snap(item, NOW.plusMinutes(10), 0L);
        snap(item, NOW, 110L);
        snap(item, NOW.minusHours(24), 0L);
        snap(item, NOW.minusHours(24).minusMinutes(10), 100L);

        PriceSummaryResponse summary = only();

        assertThat(summary.minPrice()).isEqualTo(110L);
        assertThat(summary.dayAgoPrice()).isEqualTo(100L);
    }

    /** 가격이 없는 기록만 몇 시간째 쌓여도 마지막 가격을 보여 준다. */
    @Test
    void keepsTheLastPriceWhenLaterRecordsHaveNone() {
        TrackedItem item = saveItem("1001");
        snap(item, NOW, 110L);
        snap(item, NOW.plusHours(7), null);
        snap(item, NOW.plusHours(8), 0L);

        PriceSummaryResponse summary = only();

        assertThat(summary.minPrice()).isEqualTo(110L);
        assertThat(summary.collectedAt().toInstant()).isEqualTo(NOW.toInstant());
    }

    @Test
    void returnsEveryActiveItemThatHasAPrice() {
        TrackedItem first = saveItem("1001");
        TrackedItem second = saveItem("1002");
        saveItem("never-priced");
        TrackedItem stopped = saveItem("1003");
        snap(first, NOW, 100L);
        snap(second, NOW, 200L);
        snap(stopped, NOW, 300L);
        stopped.setActive(false);
        trackedItemRepository.save(stopped);

        assertThat(summaries()).extracting(PriceSummaryResponse::itemId, PriceSummaryResponse::minPrice)
                .containsExactly(
                        tuple(first.getId(), 100L),
                        tuple(second.getId(), 200L));
    }

    private PriceSummaryResponse only() {
        assertThat(summaries()).hasSize(1);
        return summaries().getFirst();
    }

    private List<PriceSummaryResponse> summaries() {
        ResponseEntity<PriceSummaryResponse[]> response =
                rest.getForEntity("/api/items/summary", PriceSummaryResponse[].class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return List.of(response.getBody());
    }

    private TrackedItem saveItem(String externalId) {
        return trackedItemRepository.save(new TrackedItem(externalId, externalId, "50010"));
    }

    private void snap(TrackedItem item, OffsetDateTime collectedAt, Long minPrice) {
        priceSnapshotRepository.save(new PriceSnapshot(item, collectedAt, minPrice, collectedAt));
    }
}
