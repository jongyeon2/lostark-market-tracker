package com.lostark.tracker.market.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * {@code GET /markets/options} 응답 전체. 필요한 것은 {@code Classes}뿐이다. 아바타 페이지의 직업 드롭다운에 쓰는
 * 플레이 가능 직업 30종(버서커…가디언나이트)이다. Categories/ItemGrades/ItemTiers는 무시한다. 카테고리 코드는 이
 * 기능에서 고정 상수이고 티어/등급 필터는 범위 밖이다(사용자 결정: 직업 드롭다운만).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MarketOptionsResponse(
        @JsonProperty("Classes") List<String> classes) {

    public MarketOptionsResponse {
        classes = classes == null ? List.of() : classes;
    }
}
