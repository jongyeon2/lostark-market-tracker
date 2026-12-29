package com.lostark.tracker.collection.service;

import java.time.OffsetDateTime;

/**
 * 품목 하나의 조회 결과. SUCCESS는 {@code minPrice}(CurrentMinPrice, 실시간 최저 호가)와 전일 체결 평균가
 * {@code yDayAvgPrice}(YDayAvgPrice, 함께 전달하는 별개 지표로 minPrice와 절대 섞지 않는다), 그리고 실제 호출 완료
 * 시각({@code fetchedAt})을 담는다. FAILED는 분류 마커 {@code failureReason}을 담는다(예: RATE_LIMITED / TRANSIENT
 * / NOT_FOUND / CLIENT_ERROR / AUTH. API 키는 절대 담지 않는다). 수집기는 join 이후 SUCCESS 결과만 저장하므로,
 * 느리거나 실패한 품목은 스냅샷을 남기지 않고 collection_run 건수에만 반영된다. {@code yDayAvgPrice}는 Phase 17.4
 * 백필 저장에 쓰이며 API가 생략하면 null일 수 있다.
 */
public record ItemFetchResult(
        Long trackedItemId,
        Outcome outcome,
        Long minPrice,
        Long recentPrice,
        Double yDayAvgPrice,
        OffsetDateTime fetchedAt,
        String failureReason) {

    /** NO_LISTING: 거래 조건이 지정된 품목에 지금 매물이 없음 — 실패가 아닌 정상 답(스냅샷 없이 건너뜀). */
    public enum Outcome {SUCCESS, FAILED, NO_LISTING}

    public static ItemFetchResult success(Long trackedItemId, Long minPrice, Long recentPrice,
                                          Double yDayAvgPrice, OffsetDateTime fetchedAt) {
        return new ItemFetchResult(trackedItemId, Outcome.SUCCESS, minPrice, recentPrice, yDayAvgPrice, fetchedAt, null);
    }

    public static ItemFetchResult failed(Long trackedItemId, String failureReason) {
        return new ItemFetchResult(trackedItemId, Outcome.FAILED, null, null, null, null, failureReason);
    }

    public static ItemFetchResult noListing(Long trackedItemId) {
        return new ItemFetchResult(trackedItemId, Outcome.NO_LISTING, null, null, null, null, null);
    }

    public boolean isNoListing() {
        return outcome == Outcome.NO_LISTING;
    }

    public boolean isSuccess() {
        return outcome == Outcome.SUCCESS;
    }
}
