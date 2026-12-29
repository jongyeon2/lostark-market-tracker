package com.lostark.tracker.price.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * 특정 날짜의 품목 하나에 대해 백필된 일별 평균가. {@link DailyStatSource}로 출처를 표시한다(Phase 17.4, D-05).
 * {@code price_snapshot} 안이 아니라 옆에 순수하게 추가한 계층이며, collect/cache/event-impact는 이 테이블을
 * 건드리지 않는다.
 *
 * <p>이 엔티티는 조회와 검증(V6에 대한 {@code ddl-auto=validate})에 쓴다. 실제 쓰기는
 * {@link com.lostark.tracker.price.repository.ItemDailyStatRepository}의 멱등 네이티브 upsert이므로, 다시 실행하면
 * 중복 행을 추가하지 않고 {@code avgPrice}를 그 자리에서 갱신한다(D-03). 타임스탬프는 {@code GameEvent}의
 * {@code @PrePersist}/{@code @PreUpdate} 패턴을 따른다.
 */
@Entity
@Table(name = "item_daily_stats")
public class ItemDailyStat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 스칼라 FK 컬럼(@ManyToOne 없음): 백필 계층은 tracked_item을 id로만 참조해, 이 테이블을 price_snapshot 연관
    // 그래프와 분리한다.
    @Column(name = "tracked_item_id", nullable = false)
    private Long trackedItemId;

    @Column(name = "stat_date", nullable = false)
    private LocalDate statDate;

    @Column(name = "avg_price", nullable = false, precision = 18, scale = 4)
    private BigDecimal avgPrice;

    /** 그날의 거래량(V12). DETAIL_STATS 행에만 있고, 모르면 null — 0(거래 없음)과 구분한다. */
    @Column(name = "trade_count")
    private Long tradeCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    private DailyStatSource source;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected ItemDailyStat() {
    }

    public ItemDailyStat(Long trackedItemId, LocalDate statDate, BigDecimal avgPrice, DailyStatSource source) {
        this.trackedItemId = trackedItemId;
        this.statDate = statDate;
        this.avgPrice = avgPrice;
        this.source = source;
    }

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() {
        return id;
    }

    public Long getTrackedItemId() {
        return trackedItemId;
    }

    public LocalDate getStatDate() {
        return statDate;
    }

    public BigDecimal getAvgPrice() {
        return avgPrice;
    }

    public Long getTradeCount() {
        return tradeCount;
    }

    public DailyStatSource getSource() {
        return source;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
