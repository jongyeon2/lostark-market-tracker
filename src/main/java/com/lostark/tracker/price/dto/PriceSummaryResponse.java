package com.lostark.tracker.price.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 시세 표의 한 줄에 필요한 값.
 *
 * <p>모든 값의 기준은 지금이 아니라 이 품목의 마지막 가격을 모은 시각({@code collectedAt})이다. 매물이 없어 며칠째 가격이
 * 없는 품목은 며칠 전의 값이 나오므로, 화면은 {@code collectedAt}을 보고 오래된 값을 구분해야 한다.
 *
 * @param minPrice 가장 최근 최저가
 * @param collectedAt 그 가격을 모은 시각(UTC)
 * @param dayAgoPrice {@code collectedAt}보다 24시간 전의 최저가. 그때 모은 값이 없으면 6시간 앞까지 찾고, 그래도 없으면 null
 * @param changeRate {@code minPrice / dayAgoPrice - 1}. 0.05는 5% 오른 것이다. {@code dayAgoPrice}가 없으면 null
 * @param trend {@code collectedAt}까지 7일의 가격을 24시간 간격으로 고른 점(오래된 순, 최대 8개). 마지막 점이
 * {@code minPrice}다. 모은 값이 없는 날은 빠진다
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
