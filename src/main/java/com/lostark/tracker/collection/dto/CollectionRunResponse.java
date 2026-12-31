package com.lostark.tracker.collection.dto;

import com.lostark.tracker.collection.domain.CollectionRun;

import java.time.OffsetDateTime;

/**
 * 끝난 수집 한 번의 결과.
 *
 * @param succeeded 응답을 받은 품목 수. 응답은 왔지만 가격이 비어 있던 품목도 들어 있다.
 * @param noListing 거래소에 매물이 없던 품목 수. 실패가 아니다.
 * @param reason    실패한 원인이 분명할 때만 있다({@code AUTH_ERROR}, {@code RATE_LIMITED}). 없으면 null.
 */
public record CollectionRunResponse(
        OffsetDateTime startedAt, String status, int succeeded, int noListing, int failed, String reason) {

    public static CollectionRunResponse from(CollectionRun run) {
        int noListing = run.getItemsAttempted() - run.getItemsSucceeded() - run.getItemsFailed();
        return new CollectionRunResponse(run.getStartedAt(), run.getStatus(), run.getItemsSucceeded(), noListing,
                run.getItemsFailed(), run.getSummaryMessage());
    }
}
