package com.lostark.tracker.collection.service;

import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.DailyStatSource;
import com.lostark.tracker.price.domain.ItemDailyStat;
import com.lostark.tracker.price.repository.ItemDailyStatRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

/**
 * YDayAvgPrice 백필 저장(Phase 17.4, plan 02)을 Testcontainers에서 고정한다: 소수를 보존한 KST 전날 날짜 기록, 멱등
 * 재저장, null이나 0이면 무동작, fail-open 계약(리포지토리 오류가 수집 틱으로 절대 전파되지 않음). stat_date가
 * 결정적이도록 시계를 고정하며, 실제 API는 호출하지 않는다(ItemFetchResult를 직접 만든다).
 */
@SpringBootTest
@ActiveProfiles("test")
class BackfillCaptureServiceIT extends PostgresRedisContainers {

    @Autowired
    ItemDailyStatRepository itemDailyStatRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;

    // 2026-07-07 14:00 KST -> KST 오늘은 2026-07-07이고, YDayAvgPrice는 전날(2026-07-06) 값이다.
    private static final Instant FIXED = Instant.parse("2026-07-07T05:00:00Z");
    private static final LocalDate EXPECTED_STAT_DATE = LocalDate.of(2026, 7, 6);
    private static final OffsetDateTime FETCHED_AT = OffsetDateTime.parse("2026-07-07T05:00:00Z");

    private BackfillCaptureService service;
    private TrackedItem item;

    @BeforeEach
    void setUp() {
        itemDailyStatRepository.deleteAll();
        item = trackedItemRepository.save(new TrackedItem("BCS-IT-" + System.nanoTime(), "유물 원한 각인서", "40000"));
        service = new BackfillCaptureService(itemDailyStatRepository, Clock.fixed(FIXED, ZoneOffset.UTC));
    }

    @AfterEach
    void tidy() {
        // 공유 Testcontainers DB를 깨끗이 유지해 item_daily_stats가 FK로 다른 IT를 막지 않게 한다.
        itemDailyStatRepository.deleteAll();
        trackedItemRepository.deleteById(item.getId());
    }

    @Test
    void capturesYDayAvgForPreviousKstDayPreservingDecimal() {
        service.captureYDayAvg(item, ItemFetchResult.success(item.getId(), 145500L, null, 147007.4, FETCHED_AT));

        List<ItemDailyStat> rows = itemDailyStatRepository.findAll();
        assertThat(rows).hasSize(1);
        ItemDailyStat row = rows.get(0);
        assertThat(row.getTrackedItemId()).isEqualTo(item.getId());
        assertThat(row.getStatDate()).isEqualTo(EXPECTED_STAT_DATE);
        assertThat(row.getSource()).isEqualTo(DailyStatSource.YDAY_AVG);
        assertThat(row.getAvgPrice()).isEqualByComparingTo(new BigDecimal("147007.4"));
    }

    @Test
    void repeatedCaptureIsIdempotent() {
        ItemFetchResult result = ItemFetchResult.success(item.getId(), 145500L, null, 147007.4, FETCHED_AT);
        service.captureYDayAvg(item, result);
        service.captureYDayAvg(item, result);
        assertThat(itemDailyStatRepository.findAll()).hasSize(1);
    }

    @Test
    void nullYDayAvgPriceIsNoOp() {
        service.captureYDayAvg(item, ItemFetchResult.success(item.getId(), 145500L, null, null, FETCHED_AT));
        assertThat(itemDailyStatRepository.findAll()).isEmpty();
    }

    /** 거래소는 어제 거래가 없던 품목의 YDayAvgPrice를 0으로 준다. 평균이 0골드라는 뜻이 아니다. */
    @Test
    void zeroYDayAvgPriceMeansNoTradeAndIsNotStored() {
        service.captureYDayAvg(item, ItemFetchResult.success(item.getId(), 145500L, null, 0.0, FETCHED_AT));
        assertThat(itemDailyStatRepository.findAll()).isEmpty();
    }

    @Test
    void zeroYDayAvgPriceDoesNotOverwriteStoredAverage() {
        service.captureYDayAvg(item, ItemFetchResult.success(item.getId(), 145500L, null, 147007.4, FETCHED_AT));
        service.captureYDayAvg(item, ItemFetchResult.success(item.getId(), 145500L, null, 0.0, FETCHED_AT));

        assertThat(itemDailyStatRepository.findAll()).singleElement()
                .satisfies(row -> assertThat(row.getAvgPrice()).isEqualByComparingTo(new BigDecimal("147007.4")));
    }

    @Test
    void captureIsFailOpen_repoErrorNeverPropagates() {
        // 저장되지 않은 품목(id == null)은 upsert에 null tracked_item_id를 바인딩해 서비스 안에서 오류를 낸다. 수집
        // 틱이 깨지지 않도록 fail-open이 이를 삼켜야 한다. 행은 쓰이지 않는다.
        TrackedItem unsaved = new TrackedItem("BCS-IT-unsaved-" + System.nanoTime(), "x", "40000");
        assertThatNoException().isThrownBy(() ->
                service.captureYDayAvg(unsaved, ItemFetchResult.success(999L, 1L, null, 500.0, FETCHED_AT)));
        assertThat(itemDailyStatRepository.findAll()).isEmpty();
    }
}
