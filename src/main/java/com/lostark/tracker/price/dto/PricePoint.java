package com.lostark.tracker.price.dto;

import java.time.OffsetDateTime;

/**
 * (다운샘플링됐을 수도 있는) 가격 선의 한 점. 원본 모드에서는 {@code collectedAt}+{@code minPrice}가 스냅샷의 값
 * 그대로이고 {@code sampleCount}는 null이다. 다운샘플 모드에서는 {@code collectedAt}이 버킷 시작 시각,
 * {@code minPrice}가 버킷의 {@code round(avg(min_price))}, {@code sampleCount}가 버킷에서 가격이 있는
 * 스냅샷 수다(D-07/D-08). 가격이 없는 스냅샷은 어느 모드에서도 넣지 않는다. UTC ISO-8601(D-11).
 */
public record PricePoint(
        OffsetDateTime collectedAt,
        Long minPrice,
        Integer sampleCount
) {
}
