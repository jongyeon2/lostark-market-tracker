package com.lostark.tracker.price.dto;

import com.lostark.tracker.price.domain.PriceSnapshot;

import java.time.OffsetDateTime;

/**
 * 가격 선의 한 점: {@code collectedAt}(UTC ISO-8601, D-11) + {@code minPrice}. 타임라인의 {@code snapshots} 배열은
 * 이 점들을 {@code collectedAt} 오름차순으로 담는다(D-04).
 */
public record SnapshotPoint(
        OffsetDateTime collectedAt,
        Long minPrice
) {
    public static SnapshotPoint from(PriceSnapshot snapshot) {
        return new SnapshotPoint(snapshot.getCollectedAt(), snapshot.getMinPrice());
    }
}
