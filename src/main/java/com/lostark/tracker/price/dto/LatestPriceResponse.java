package com.lostark.tracker.price.dto;

import java.time.OffsetDateTime;

/**
 * 최소한의 최신가 응답: "얼마"({@code minPrice})와 "언제"({@code collectedAt})를 {@code itemId}와 함께
 * 담는다(D-02). 의도적으로 스냅샷 엔티티 전체를 쓰지 않는다. 행 전체를 캐시하면 필요 이상을 가져오는 셈이고, 작은
 * DTO가 Redis 값(과 JSON)을 작게 유지한다.
 *
 * <p>{@code collectedAt}은 UTC ISO-8601({@code ...Z}, D-11)로 직렬화하는 {@link OffsetDateTime}이라, 캐시된 값이
 * 저장된 시각 그대로 Redis를 왕복한다. 서버에서 시간대를 변환하지 않는 것이 KST/UTC 9시간 오차 버그를 막는다.
 * camelCase 필드는 일관된 API를 위해 {@code TrackedItemResponse}와 맞췄다.
 *
 * <p>{@code iconUrl}/{@code itemGroup}/{@code roleGroup}은 서비스가 미스에서 캐시를 채울 때 가격과 함께 넣는 정적
 * 부가 정보다. 그래서 캐시 히트는 추가 DB 조회 없이 이 값을 반환한다(API-02의 DB 조회 0회 특성 유지).
 */
public record LatestPriceResponse(
        Long itemId,
        Long minPrice,
        OffsetDateTime collectedAt,
        String iconUrl,
        String itemGroup,
        String roleGroup
) {
}
