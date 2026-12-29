package com.lostark.tracker.item.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * Request body for creating a tracked item. Bound instead of the entity to avoid mass-assignment
 * of id/active (T-02-01).
 */
public record TrackedItemRequest(
        @NotBlank String externalItemId,
        @NotBlank String displayName,
        String category,
        // 선택: 거래 조건(V11). 2부 주문서처럼 같은 Id가 거래 조건별 품목일 때만 — 생략(null)이면 일반 품목.
        @PositiveOrZero Integer tradeRemainCount
) {
    /** 거래 조건 구분이 없는 일반 품목. */
    public TrackedItemRequest(String externalItemId, String displayName, String category) {
        this(externalItemId, displayName, category, null);
    }
}
