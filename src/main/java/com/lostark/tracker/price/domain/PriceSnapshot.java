package com.lostark.tracker.price.domain;

import com.lostark.tracker.item.domain.TrackedItem;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.OffsetDateTime;

/**
 * One collected price point for a tracked item at a tick-normalized instant.
 * {@code UNIQUE(tracked_item_id, collected_at)} makes collection idempotent (DATA-01).
 * 일별 평균가·거래량은 {@link ItemDailyStat}에 있다.
 */
@Entity
@Table(
        name = "price_snapshot",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_price_snapshot_item_time",
                columnNames = {"tracked_item_id", "collected_at"}
        )
)
public class PriceSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tracked_item_id", nullable = false)
    private TrackedItem trackedItem;

    @Column(name = "collected_at", nullable = false)
    private OffsetDateTime collectedAt;

    @Column(name = "min_price")
    private Long minPrice;

    /** 최근 거래가(API RecentPrice, V12). 호가인 {@code minPrice}와 다른 지표이며 V12 이전 행은 null. */
    @Column(name = "recent_price")
    private Long recentPrice;

    @Column(name = "fetched_at", nullable = false)
    private OffsetDateTime fetchedAt;

    protected PriceSnapshot() {
    }

    public PriceSnapshot(TrackedItem trackedItem, OffsetDateTime collectedAt, Long minPrice, OffsetDateTime fetchedAt) {
        this(trackedItem, collectedAt, minPrice, null, fetchedAt);
    }

    public PriceSnapshot(TrackedItem trackedItem, OffsetDateTime collectedAt, Long minPrice, Long recentPrice,
                         OffsetDateTime fetchedAt) {
        this.trackedItem = trackedItem;
        this.collectedAt = collectedAt;
        this.minPrice = minPrice;
        this.recentPrice = recentPrice;
        this.fetchedAt = fetchedAt;
    }

    public Long getId() {
        return id;
    }

    public TrackedItem getTrackedItem() {
        return trackedItem;
    }

    public OffsetDateTime getCollectedAt() {
        return collectedAt;
    }

    public Long getMinPrice() {
        return minPrice;
    }

    public Long getRecentPrice() {
        return recentPrice;
    }

    public OffsetDateTime getFetchedAt() {
        return fetchedAt;
    }
}
