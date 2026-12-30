package com.lostark.tracker.price.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 시세 표의 한 줄에 필요한 값.
 *
 * @param minPrice 가장 최근 최저가
 * @param collectedAt 그 가격을 모은 시각(UTC)
 * @param dayAgoPrice {@code collectedAt}보다 24시간 전의 최저가. 그때 모은 값이 없으면 null
 * @param changeRate {@code minPrice / dayAgoPrice - 1}. 0.05는 5% 오른 것이다. {@code dayAgoPrice}가 없으면 null
 * @param trend 최근 7일의 가격을 24시간 간격으로 고른 점(오래된 순, 최대 8개). 마지막 점이 지금 가격이다. 모은 값이
 * 없는 날은 빠진다
 */
public record PriceSummaryResponse(
        long itemId,
        long minPrice,
        OffsetDateTime collectedAt,
        Long dayAgoPrice,
        BigDecimal changeRate,
        List<SnapshotPoint> trend
) {
}
