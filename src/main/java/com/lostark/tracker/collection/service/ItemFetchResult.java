package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.domain.ItemOutcome;

import java.time.OffsetDateTime;

/**
 * 품목 하나의 조회 결과. SUCCESS는 {@code minPrice}(CurrentMinPrice, 실시간 최저 호가)와 전일 체결 평균가
 * {@code yDayAvgPrice}(YDayAvgPrice, 함께 전달하는 별개 지표로 minPrice와 절대 섞지 않는다), 그리고 실제 호출 완료
 * 시각({@code fetchedAt})을 담는다. 그 밖의 결과는 이유({@link ItemOutcome})만 담는다. 수집기는 join 이후 SUCCESS
 * 결과만 스냅샷으로 저장하고, 모든 결과의 이유를 collection_item_result에 남긴다. {@code yDayAvgPrice}는 Phase 17.4
 * 백필 저장에 쓰이며 API가 생략하면 null일 수 있다.
 */
public record ItemFetchResult(
        Long trackedItemId,
        ItemOutcome outcome,
        Long minPrice,
        Long recentPrice,
        Double yDayAvgPrice,
        OffsetDateTime fetchedAt) {

    public static ItemFetchResult success(Long trackedItemId, Long minPrice, Long recentPrice,
                                          Double yDayAvgPrice, OffsetDateTime fetchedAt) {
        return new ItemFetchResult(trackedItemId, ItemOutcome.SUCCESS, minPrice, recentPrice, yDayAvgPrice, fetchedAt);
    }

    /** 가격을 얻지 못한 결과. */
    public static ItemFetchResult withoutPrice(Long trackedItemId, ItemOutcome outcome) {
        return new ItemFetchResult(trackedItemId, outcome, null, null, null, null);
    }

    public boolean isNoListing() {
        return outcome == ItemOutcome.NO_LISTING;
    }

    public boolean isSuccess() {
        return outcome == ItemOutcome.SUCCESS;
    }
}
