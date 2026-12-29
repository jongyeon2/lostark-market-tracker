package com.lostark.tracker.collection.dto;

import com.lostark.tracker.collection.domain.CollectionRun;

import java.time.OffsetDateTime;

/**
 * 수집 파이프라인 상태 스냅샷(OPS-01, D-12): 최근 실행의 시각, 품목별 건수, 상태, 분류 마커
 * {@code summaryMessage}(AUTH_ERROR / RATE_LIMITED 또는 null). 건수·시각·마커만 담는다. API 키, Authorization 헤더
 * 등 비밀값을 담을 필드는 의도적으로 두지 않았다(마커는 Phase 2에서 만들 때부터 안전하다).
 */
public record CollectionHealthResponse(
        OffsetDateTime lastRunAt,
        OffsetDateTime startedAt,
        int itemsAttempted,
        int itemsSucceeded,
        int itemsFailed,
        String status,
        String summaryMessage
) {
    /** 최근 실행을 응답으로 변환한다. {@code lastRunAt}은 종료 시각이다(D-12). */
    public static CollectionHealthResponse from(CollectionRun run) {
        return new CollectionHealthResponse(
                run.getFinishedAt(),
                run.getStartedAt(),
                run.getItemsAttempted(),
                run.getItemsSucceeded(),
                run.getItemsFailed(),
                run.getStatus(),
                run.getSummaryMessage());
    }

    /** 파이프라인이 아직 한 번도 실행되지 않았을 때의 응답. 오류 없이 상태 {@code NO_RUNS}를 반환한다. */
    public static CollectionHealthResponse noRuns() {
        return new CollectionHealthResponse(null, null, 0, 0, 0, "NO_RUNS", null);
    }
}
