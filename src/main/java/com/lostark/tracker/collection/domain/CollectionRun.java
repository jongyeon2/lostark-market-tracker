package com.lostark.tracker.collection.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;

/**
 * 실행 이력: 수집 틱마다 한 행을 남겨 시작·종료 시각과 품목별 결과 건수를 기록한다(DATA-04). 값은 Phase 2의
 * 스케줄러가 채우며, 모델은 여기서 확정한다.
 */
@Entity
@Table(name = "collection_run")
public class CollectionRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "started_at", nullable = false)
    private OffsetDateTime startedAt;

    @Column(name = "finished_at")
    private OffsetDateTime finishedAt;

    @Column(name = "items_attempted", nullable = false)
    private int itemsAttempted;

    @Column(name = "items_succeeded", nullable = false)
    private int itemsSucceeded;

    @Column(name = "items_failed", nullable = false)
    private int itemsFailed;

    @Column(name = "status", nullable = false, length = 40)
    private String status;

    /**
     * 실행 단위 신호를 나타내는 nullable 분류 마커(예: AUTH_ERROR, RATE_LIMITED). 이후 /health(Phase 3)에서
     * 노출한다. API 키나 비밀값은 절대 담지 않는다(D-08, D-14).
     */
    @Column(name = "summary_message", length = 500)
    private String summaryMessage;

    protected CollectionRun() {
    }

    public CollectionRun(OffsetDateTime startedAt, OffsetDateTime finishedAt,
                         int itemsAttempted, int itemsSucceeded, int itemsFailed, String status) {
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
        this.itemsAttempted = itemsAttempted;
        this.itemsSucceeded = itemsSucceeded;
        this.itemsFailed = itemsFailed;
        this.status = status;
    }

    /**
     * 실행 생명주기의 마지막 갱신(D-12): 종료 시각, 품목별 건수, 건수 기반 상태를 기록한다.
     * {@code itemsAttempted}는 생성 시 고정되고, 여기서는 결과만 기록한다.
     */
    public void finish(OffsetDateTime finishedAt, int itemsSucceeded, int itemsFailed, String status) {
        this.finishedAt = finishedAt;
        this.itemsSucceeded = itemsSucceeded;
        this.itemsFailed = itemsFailed;
        this.status = status;
    }

    public Long getId() {
        return id;
    }

    public OffsetDateTime getStartedAt() {
        return startedAt;
    }

    public OffsetDateTime getFinishedAt() {
        return finishedAt;
    }

    public int getItemsAttempted() {
        return itemsAttempted;
    }

    public int getItemsSucceeded() {
        return itemsSucceeded;
    }

    public int getItemsFailed() {
        return itemsFailed;
    }

    public String getStatus() {
        return status;
    }

    public String getSummaryMessage() {
        return summaryMessage;
    }

    /** 실행 분류 마커를 설정한다(AUTH_ERROR / RATE_LIMITED / ...). 마커만 담고 비밀값은 절대 담지 않는다. */
    public void setSummaryMessage(String summaryMessage) {
        this.summaryMessage = summaryMessage;
    }
}
