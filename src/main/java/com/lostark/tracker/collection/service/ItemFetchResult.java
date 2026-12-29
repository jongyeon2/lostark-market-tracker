package com.lostark.tracker.collection.service;

import java.time.OffsetDateTime;

/**
 * Outcome of one item's fetch. A SUCCESS carries the {@code minPrice} (from CurrentMinPrice, the
 * real-time min ask) plus the previous-day traded average {@code yDayAvgPrice} (from YDayAvgPrice,
 * a separate metric carried alongside — never mixed into minPrice) and the real call-completion
 * instant ({@code fetchedAt}); a FAILED carries a categorical {@code failureReason} marker (e.g.
 * RATE_LIMITED / TRANSIENT / NOT_FOUND / CLIENT_ERROR / AUTH — NEVER the API key). The collector
 * persists only SUCCESS results (after the join), so a slow or failed item writes no snapshot and is
 * reflected only in the collection_run counts. {@code yDayAvgPrice} feeds the Phase 17.4 backfill
 * capture and may be null when the API omits it.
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
