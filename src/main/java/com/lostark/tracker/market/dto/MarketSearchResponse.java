package com.lostark.tracker.market.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * 거래소 검색 기능용 {@code POST /markets/items} 목록 응답 전체: 페이지로 나뉜 {@link MarketSearchItem} 행과 페이지
 * 메타데이터. PageSize는 업스트림 API가 10으로 고정하며, 프론트는 {@code totalCount}로 전체 페이지 수를 구해
 * 이전/다음 + 페이지 번호를 그린다.
 *
 * <p>camelCase 필드와 {@link JsonAlias}를 쓰는 이유는 {@link MarketSearchItem}과 같다. 이 DTO는 (camelCase를
 * 기대하는) 프론트로 직렬화되므로 {@code @JsonProperty}를 쓰면 PascalCase가 잘못 나간다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MarketSearchResponse(
        @JsonAlias("PageNo") int pageNo,
        @JsonAlias("PageSize") int pageSize,
        @JsonAlias("TotalCount") int totalCount,
        @JsonAlias("Items") List<MarketSearchItem> items) {

    public MarketSearchResponse {
        items = items == null ? List.of() : items;
    }
}
