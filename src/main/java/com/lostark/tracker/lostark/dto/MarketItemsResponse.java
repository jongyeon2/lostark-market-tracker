package com.lostark.tracker.lostark.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * {@code POST /markets/items} 목록 응답 전체(Task 0): 페이지로 나뉜 {@code Items}와 페이지 메타데이터.
 * {@code ItemName}은 부분 일치 필터일 뿐이므로, 수집기는 {@code Items[].Id}를 저장된 external_item_id와 맞춰
 * 워치리스트 품목을 찾는다(D-05).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MarketItemsResponse(
        @JsonProperty("PageNo") int pageNo,
        @JsonProperty("PageSize") int pageSize,
        @JsonProperty("TotalCount") int totalCount,
        @JsonProperty("Items") List<MarketItem> items) {

    public MarketItemsResponse {
        items = items == null ? List.of() : items;
    }
}
