package com.lostark.tracker.lostark.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * {@code GET /markets/items/{id}} 상세 배열의 원소 하나(Phase 17.4). 최근 약 14일의 일별 체결 평균인
 * {@code Stats[]}만 매핑하고 나머지는 무시한다. 상세 Stats 백필 러너가 과거 공백을 채울 때 쓴다(D-01 소스 ②). 이
 * 엔드포인트는 id 하나에 원소를 여러 개 반환할 수 있으며(예: 각인서의 귀속·1회 거래 원소와 자유 거래 원소),
 * {@code LostarkApiClient.getItemDetail}이 실제 거래가 있는 원소를 고른다. {@code stats}는 절대 null이 아니다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ItemDetailResponse(
        @JsonProperty("Stats") List<MarketStat> stats,
        // 상세 응답은 같은 Id의 거래 조건별 원소 배열 — 주문서는 원소마다 TradeRemainCount가 다르다.
        @JsonProperty("TradeRemainCount") Integer tradeRemainCount) {

    public ItemDetailResponse {
        stats = stats == null ? List.of() : stats;
    }

    /** 거래 조건 구분이 없는 일반 품목의 상세. */
    public ItemDetailResponse(List<MarketStat> stats) {
        this(stats, null);
    }
}
