package com.lostark.tracker.price.dto;

import com.lostark.tracker.price.repository.DailyPriceView;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** 가격 선의 한 점: 모은 시각(UTC)과 그때의 최저가. */
public record SnapshotPoint(
        OffsetDateTime collectedAt,
        Long minPrice
) {
    public static SnapshotPoint from(DailyPriceView price) {
        return new SnapshotPoint(price.getCollectedAt().atOffset(ZoneOffset.UTC), price.getMinPrice());
    }
}
