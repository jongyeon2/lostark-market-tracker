package com.lostark.tracker.collection.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 수집 실행 하나에서 품목 하나의 결과(V13). 30일 뒤 지운다. */
@Entity
@Table(name = "collection_item_result")
public class CollectionItemResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "collection_run_id", nullable = false)
    private Long collectionRunId;

    @Column(name = "tracked_item_id", nullable = false)
    private Long trackedItemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 20)
    private ItemOutcome outcome;

    /** SUCCESS가 아니면 null. */
    @Column(name = "min_price")
    private Long minPrice;

    protected CollectionItemResult() {
    }

    public CollectionItemResult(Long collectionRunId, Long trackedItemId, ItemOutcome outcome, Long minPrice) {
        this.collectionRunId = collectionRunId;
        this.trackedItemId = trackedItemId;
        this.outcome = outcome;
        this.minPrice = minPrice;
    }

    public Long getCollectionRunId() {
        return collectionRunId;
    }

    public Long getTrackedItemId() {
        return trackedItemId;
    }

    public ItemOutcome getOutcome() {
        return outcome;
    }

    public Long getMinPrice() {
        return minPrice;
    }
}
