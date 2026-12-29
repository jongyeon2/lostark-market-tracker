package com.lostark.tracker.price.repository;

import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.DailyStatSource;
import com.lostark.tracker.price.domain.ItemDailyStat;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 백필 일별 평균 계층(Phase 17.4, plan 01)의 저장 계약을 Testcontainers PostgreSQL에서 고정한다: 멱등 upsert(중복이
 * 아니라 갱신), 소스별 공존, 양 끝을 포함하는 오름차순 기간 조회. 실제 API나 API 키는 쓰지 않는다.
 */
@SpringBootTest
@ActiveProfiles("test")
class ItemDailyStatRepositoryIT extends PostgresRedisContainers {

    @Autowired
    ItemDailyStatRepository itemDailyStatRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;

    private static final LocalDate TODAY = LocalDate.of(2026, 7, 7);

    private Long itemId;

    @BeforeEach
    void clean() {
        // 이 계획에서 추가한 테이블만 비운다. price_snapshot은 절대 건드리지 않고(Core Value 가드) tracked_item
        // 전체 삭제도 하지 않는다(공유 Testcontainers DB에서는 다른 테스트의 price_snapshot 행이 FK로 막는다).
        // 실행마다 고유한 external_item_id로 품목 식별 유니크 제약(V11)을 피한다.
        itemDailyStatRepository.deleteAll();
        String externalId = "IDS-IT-" + System.nanoTime();
        itemId = trackedItemRepository.save(new TrackedItem(externalId, "융화 재료", "50010")).getId();
    }

    @AfterEach
    void tidy() {
        // item_daily_stats는 공유 Testcontainers DB에서 tracked_item의 새로운 자식이다. 행을 남기면 다른 모든 IT의
        // tracked_item.deleteAll()이 FK로 막힌다. 우리 테이블을 비우고 테스트별 시드는 id로 지운다(위의 deleteAll
        // 이후 자식이 없으므로 안전하다).
        itemDailyStatRepository.deleteAll();
        trackedItemRepository.deleteById(itemId);
    }

    @Test
    void upsertIsIdempotent_sameKeyRefreshesInPlaceInsteadOfDuplicating() {
        // 같은 (품목, 날짜, 소스)에 서로 다른 avg_price 두 번 -> 마지막 값을 담은 행이 정확히 하나.
        itemDailyStatRepository.upsertDailyStat(itemId, TODAY, new BigDecimal("100.0000"),
                DailyStatSource.YDAY_AVG.name());
        itemDailyStatRepository.upsertDailyStat(itemId, TODAY, new BigDecimal("200.0000"),
                DailyStatSource.YDAY_AVG.name());

        assertThat(itemDailyStatRepository.findAll()).hasSize(1);
        assertThat(itemDailyStatRepository.findAll().get(0).getAvgPrice())
                .isEqualByComparingTo(new BigDecimal("200"));
    }

    @Test
    void tradeCountFillsExistingRowAndIsNeverErasedByNull() {
        String source = DailyStatSource.DETAIL_STATS.name();
        // V12 이전에 저장된 행(거래량 없음) → 재백필이 채운다 → 거래량을 모르는 갱신이 와도 지워지지 않는다.
        itemDailyStatRepository.upsertDailyStat(itemId, TODAY, new BigDecimal("100"), source);
        assertThat(itemDailyStatRepository.findAll().get(0).getTradeCount()).isNull();

        itemDailyStatRepository.upsertDailyStat(itemId, TODAY, new BigDecimal("110"), 725L, source);
        assertThat(itemDailyStatRepository.findAll().get(0).getTradeCount()).isEqualTo(725L);

        itemDailyStatRepository.upsertDailyStat(itemId, TODAY, new BigDecimal("120"), source);
        assertThat(itemDailyStatRepository.findAll()).hasSize(1);
        assertThat(itemDailyStatRepository.findAll().get(0).getTradeCount()).isEqualTo(725L);
        assertThat(itemDailyStatRepository.findAll().get(0).getAvgPrice()).isEqualByComparingTo("120");
    }

    @Test
    void sameItemAndDate_differentSource_coexistAsTwoRows() {
        // source 컬럼이 출처를 구분한다. YDAY_AVG와 DETAIL_STATS는 서로 다른 행이다.
        itemDailyStatRepository.upsertDailyStat(itemId, TODAY, new BigDecimal("147007.4000"),
                DailyStatSource.YDAY_AVG.name());
        itemDailyStatRepository.upsertDailyStat(itemId, TODAY, new BigDecimal("150000.0000"),
                DailyStatSource.DETAIL_STATS.name());

        assertThat(itemDailyStatRepository.findAll())
                .hasSize(2)
                .extracting(ItemDailyStat::getSource)
                .containsExactlyInAnyOrder(DailyStatSource.YDAY_AVG, DailyStatSource.DETAIL_STATS);
    }

    @Test
    void windowFinderReturnsInclusiveAscendingSubset() {
        // 사흘 치를 시드하고 [오늘-2, 오늘-1]을 조회 -> 정확히 앞의 이틀, 오름차순, 오늘은 제외.
        itemDailyStatRepository.upsertDailyStat(itemId, TODAY.minusDays(2), new BigDecimal("10"),
                DailyStatSource.YDAY_AVG.name());
        itemDailyStatRepository.upsertDailyStat(itemId, TODAY.minusDays(1), new BigDecimal("20"),
                DailyStatSource.YDAY_AVG.name());
        itemDailyStatRepository.upsertDailyStat(itemId, TODAY, new BigDecimal("30"),
                DailyStatSource.YDAY_AVG.name());

        var window = itemDailyStatRepository.findByTrackedItemIdAndStatDateBetweenOrderByStatDateAsc(
                itemId, TODAY.minusDays(2), TODAY.minusDays(1));

        assertThat(window)
                .extracting(ItemDailyStat::getStatDate)
                .containsExactly(TODAY.minusDays(2), TODAY.minusDays(1));
    }
}
