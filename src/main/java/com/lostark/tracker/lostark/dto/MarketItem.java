package com.lostark.tracker.lostark.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * {@code POST /markets/items} 목록 응답의 품목 하나. 수집에서는 {@code Id} -> external_item_id, {@code Name} ->
 * display_name, {@code CurrentMinPrice} -> price_snapshot.min_price(실시간 최저 호가, D-06)로 저장한다.
 * {@code YDayAvgPrice}(전일 체결 평균. 각인서를 포함한 모든 품목에 있음, 스파이크: 유물 원한 각인서 147007.4)는
 * Phase 17.4 백필 저장(item_daily_stats, source=YDAY_AVG, D-01)을 위해 추가로 매핑한다. 이미 받아 온 목록 응답에
 * 들어 있어 추가 API 호출이 없다. {@code RecentPrice}(최근 거래가)는 price_snapshot.recent_price로 저장한다(V12).
 * 그 밖의 모르는 필드(Grade, ...)는 계속 무시한다.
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
