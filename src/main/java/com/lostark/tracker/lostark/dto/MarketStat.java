package com.lostark.tracker.lostark.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * {@code GET /markets/items/{id}} 상세 {@code Stats[]} 배열의 하루치 항목(Phase 17.4, D-01 소스 ②): {@code Date}의
 * 체결 {@code AvgPrice}와 {@code TradeCount}. 재료와 각인서 모두 실제로 거래된 배열 원소에는 약 14일이 다 채워져
 * 있다. 각인서의 귀속·1회 거래 원소에서 모두 0인 항목이 보이기 때문에 {@code getItemDetail}이 TradeCount로 원소를
 * 고른다. 백필 러너는 그래도 {@code AvgPrice <= 0} 항목을 방어적으로 건너뛴다. {@code Date}에는 시각이 붙어 올 수
 * 있으므로 호출자는 앞의 yyyy-MM-dd만 파싱한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MarketStat(
        @JsonProperty("Date") String date,
        @JsonProperty("AvgPrice") Double avgPrice,
        @JsonProperty("TradeCount") Long tradeCount) {
}
