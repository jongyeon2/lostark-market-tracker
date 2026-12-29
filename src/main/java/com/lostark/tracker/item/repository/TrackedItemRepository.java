package com.lostark.tracker.item.repository;

import com.lostark.tracker.item.domain.TrackedItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TrackedItemRepository extends JpaRepository<TrackedItem, Long> {

    /** (Id, 거래 조건)으로 한 품목을 찾는다. {@code tradeRemainCount == null}이면 {@code IS NULL}로 조회된다. */
    Optional<TrackedItem> findByExternalItemIdAndTradeRemainCount(String externalItemId, Integer tradeRemainCount);

    /**
     * 거래 조건 구분이 없는 일반 품목(trade_remain_count IS NULL)을 Id로 찾는다. 주문서처럼 같은 Id에 거래 조건별 행이
     * 여럿인 품목은 여기서 잡히지 않는다 — 그런 품목은 {@link #findByExternalItemIdAndTradeRemainCount}를 쓴다.
     */
    /** 이 Id에 거래 조건 행(trade_remain_count NOT NULL)이 있는지 — 일반 행과 섞이지 않게 하는 admin 가드용. */
    boolean existsByExternalItemIdAndTradeRemainCountIsNotNull(String externalItemId);

    /** 이 Id에 일반 행(trade_remain_count IS NULL)이 있는지. */
    boolean existsByExternalItemIdAndTradeRemainCountIsNull(String externalItemId);

    default Optional<TrackedItem> findByExternalItemId(String externalItemId) {
        return findByExternalItemIdAndTradeRemainCount(externalItemId, null);
    }

    /**
     * Active watchlist items the collector polls each tick — also the Phase 17.4 detail-Stats backfill
     * target set (all items, materials and engraving books alike; {@code quick 260707-tzj} corrected the
     * earlier material-only scope once engravings' real detail element was found).
     */
    List<TrackedItem> findByActiveTrue();
}
