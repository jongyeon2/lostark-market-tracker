package com.lostark.tracker.collect.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One item in a {@code POST /markets/items} list response. Collection persists {@code Id} ->
 * external_item_id, {@code Name} -> display_name, {@code CurrentMinPrice} -> price_snapshot.min_price
 * (real-time min ASK price, D-06). {@code YDayAvgPrice} (previous-day traded AVG, present for ALL
 * items incl. engraving books — spike: 유물 원한 각인서 147007.4) is additionally mapped for the
 * Phase 17.4 backfill capture (item_daily_stats, source=YDAY_AVG, D-01) — it rides the already-fetched
 * list response, so reading it costs zero extra API calls. {@code RecentPrice}(최근 거래가)는
 * price_snapshot.recent_price로 저장한다(V12). Other unknown fields (Grade, ...) stay ignored.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MarketItem(
        @JsonProperty("Id") long id,
        @JsonProperty("Name") String name,
        @JsonProperty("CurrentMinPrice") Long currentMinPrice,
        @JsonProperty("YDayAvgPrice") Double yDayAvgPrice,
        @JsonProperty("RecentPrice") Long recentPrice,
        // 같은 Id의 거래 조건 구분(2부 주문서 등). 일반 품목은 null — V11 / part2-domain.md §6.3.
        @JsonProperty("TradeRemainCount") Integer tradeRemainCount) {

    /** 거래 조건 구분이 없는 일반 품목. */
    public MarketItem(long id, String name, Long currentMinPrice, Double yDayAvgPrice) {
        this(id, name, currentMinPrice, yDayAvgPrice, null, null);
    }
}
