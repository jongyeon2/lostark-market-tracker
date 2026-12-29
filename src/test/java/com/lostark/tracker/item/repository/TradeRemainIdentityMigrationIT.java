package com.lostark.tracker.item.repository;

import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V11(추적 품목 식별자를 (external_item_id, trade_remain_count)로 확장)의 제약을 실제 PostgreSQL에서 검증한다.
 *
 * <p>지켜야 할 것: 같은 Id라도 거래 조건이 다르면 별도 품목으로 저장되고(2부 주문서), 같은 (Id, 거래 조건)은 막히며,
 * 거래 조건이 없는 일반 품목(NULL)도 V3처럼 Id당 하나로 막힌다 — NULLS NOT DISTINCT가 빠지면 이 마지막이 뚫린다.
 */
@SpringBootTest
@ActiveProfiles("test")
class TradeRemainIdentityMigrationIT extends PostgresRedisContainers {

    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    @Test
    void sameIdWithDifferentTradeConditionsAreSeparateItems() {
        for (int trade = 0; trade <= 2; trade++) {
            trackedItemRepository.saveAndFlush(scroll(trade));
        }

        assertThat(trackedItemRepository.count()).isEqualTo(3);
        assertThat(trackedItemRepository.findByExternalItemIdAndTradeRemainCount("66112744", 1)).isPresent();
        // 일반 품목 조회(IS NULL)는 거래 조건별 품목을 잡지 않는다.
        assertThat(trackedItemRepository.findByExternalItemId("66112744")).isEmpty();
    }

    @Test
    void duplicateIdAndTradeConditionIsRejected() {
        trackedItemRepository.saveAndFlush(scroll(1));

        assertThatThrownBy(() -> trackedItemRepository.saveAndFlush(scroll(1)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void plainItemsStayUniquePerIdBecauseNullsAreNotDistinct() {
        trackedItemRepository.saveAndFlush(new TrackedItem("66420011", "생명의 파괴석", "50010"));

        assertThatThrownBy(() -> trackedItemRepository.saveAndFlush(new TrackedItem("66420011", "생명의 파괴석", "50010")))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(trackedItemRepository.findByExternalItemId("66420011")).isPresent();
    }

    private static TrackedItem scroll(int tradeRemainCount) {
        return new TrackedItem("66112744", "5등급 귀걸이 마력 주입 주문서", "250020", null, "주문서", "MATERIAL",
                tradeRemainCount);
    }
}
