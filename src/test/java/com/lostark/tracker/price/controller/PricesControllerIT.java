package com.lostark.tracker.price.controller;

import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.DailyStatSource;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.dto.DailyStatPoint;
import com.lostark.tracker.price.dto.TimelineResponse;
import com.lostark.tracker.price.repository.ItemDailyStatRepository;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 17.4 백필 조회 병합(BACKFILL-03, D-02)을 증명한다. {@code GET /api/items/{id}/prices}는 기간 안의 백필 일별
 * 평균을 실시간 {@code snapshots}와 구분되는 별도 {@code backfill} 배열에 stat_date 오름차순으로, 기간 범위만큼
 * 담아 반환한다. 비어 있는 기간도 {@code backfill: []}와 함께 200이다. Testcontainers에서 HTTP로 왕복하며 키도
 * 네트워크도 필요 없다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class PricesControllerIT extends PostgresRedisContainers {

    @Autowired
    TestRestTemplate rest;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    ItemDailyStatRepository itemDailyStatRepository;

    // 기간: 2026-06-20..2026-06-25 (UTC). KST 달력 날짜 기준 기간도 2026-06-20..2026-06-25다.
    private static final OffsetDateTime FROM = OffsetDateTime.parse("2026-06-20T00:00:00Z");
    private static final OffsetDateTime TO = OffsetDateTime.parse("2026-06-25T00:00:00Z");
    private static final OffsetDateTime SNAP_1 = OffsetDateTime.parse("2026-06-21T15:00:00Z");
    private static final OffsetDateTime SNAP_2 = OffsetDateTime.parse("2026-06-22T15:00:00Z");

    private long itemId;

    @BeforeEach
    void seed() {
        // FK 순서: 부모보다 두 자식을 먼저 지운다.
        itemDailyStatRepository.deleteAll();
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();

        TrackedItem item = trackedItemRepository.save(
                new TrackedItem("6861099", "운명의 파괴석 결정", "50010", null, "재련재료", "MATERIAL"));
        itemId = item.getId();

        // 실제 최저 호가 스냅샷(기간 안).
        priceSnapshotRepository.save(new PriceSnapshot(item, SNAP_1, 1000L, SNAP_1));
        priceSnapshotRepository.save(new PriceSnapshot(item, SNAP_2, 1100L, SNAP_2));

        // 백필 일별 평균: 기간 안에 두 개(소스 섞임) + 기간 밖에 하나.
        itemDailyStatRepository.upsertDailyStat(itemId, LocalDate.of(2026, 6, 21),
                new BigDecimal("1050.5"), DailyStatSource.YDAY_AVG.name());
        itemDailyStatRepository.upsertDailyStat(itemId, LocalDate.of(2026, 6, 22),
                new BigDecimal("1075.0"), 725L, DailyStatSource.DETAIL_STATS.name());
        itemDailyStatRepository.upsertDailyStat(itemId, LocalDate.of(2026, 6, 30),
                new BigDecimal("9999.0"), DailyStatSource.YDAY_AVG.name());
    }

    @AfterEach
    void tidy() {
        itemDailyStatRepository.deleteAll();
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    @Test
    void backfillIsReturnedAsSeparateWindowScopedAscendingArray() {
        ResponseEntity<TimelineResponse> resp = rest.getForEntity(
                "/api/items/{id}/prices?from={from}&to={to}", TimelineResponse.class,
                itemId, FROM.toString(), TO.toString());

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        TimelineResponse body = resp.getBody();
        assertThat(body).isNotNull();

        // (a) snapshots에는 실제 최저 호가 점만 있다. 백필이 섞여 들어가지 않는다.
        assertThat(body.snapshots()).hasSize(2);
        assertThat(body.snapshots()).extracting(p -> p.minPrice()).containsExactly(1000L, 1100L);

        // (b) backfill에는 기간 안의 일별 평균만 stat_date 오름차순으로, 소스가 표시되어 있다.
        assertThat(body.backfill()).extracting(DailyStatPoint::statDate).containsExactly("2026-06-21", "2026-06-22");
        assertThat(body.backfill()).extracting(DailyStatPoint::source).containsExactly("YDAY_AVG", "DETAIL_STATS");
        assertThat(body.backfill()).extracting(DailyStatPoint::avgPrice).containsExactly(1050.5, 1075.0);
        // 거래량은 DETAIL_STATS에만 있고 YDAY_AVG는 null(V12).
        assertThat(body.backfill()).extracting(DailyStatPoint::tradeCount).containsExactly(null, 725L);
    }

    @Test
    void emptyBackfillWindowStill200sWithEmptyArray() {
        ResponseEntity<TimelineResponse> resp = rest.getForEntity(
                "/api/items/{id}/prices?from={from}&to={to}", TimelineResponse.class,
                itemId, "2027-01-01T00:00:00Z", "2027-01-05T00:00:00Z");

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().backfill()).isEmpty();
        assertThat(resp.getBody().snapshots()).isEmpty();
    }
}
