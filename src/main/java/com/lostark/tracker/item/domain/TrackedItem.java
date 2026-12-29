package com.lostark.tracker.item.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * A marketable item on the watchlist. Identified to the external API by {@code externalItemId}
 * plus a human-readable {@code displayName} (DATA-03).
 */
@Entity
@Table(name = "tracked_item")
public class TrackedItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "external_item_id", nullable = false)
    private String externalItemId;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(name = "category")
    private String category;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    // Read-path additive enrichment (V4, v1.2): nullable display metadata transcribed from the
    // Phase 12 spike curation. Never touched by collect/cache/event-impact; seed-time immutable
    // (no setters — JPA uses field access).
    @Column(name = "icon_url")
    private String iconUrl;

    @Column(name = "item_group")
    private String itemGroup;

    @Column(name = "role_group")
    private String roleGroup;

    /**
     * 거래 조건(V11). 2부 주문서·에스더의 기운처럼 같은 Id가 API 응답의 {@code TradeRemainCount}로만 갈리는 품목에서
     * 어느 조건을 추적하는지 — 0 = 구매 후 거래 불가, n = 구매 시 n회 거래 가능. 거래 조건 구분이 없는 일반 품목은
     * {@code null}이고, 수집·백필은 null일 때 기존(Id만 매칭) 동작을 그대로 한다.
     */
    @Column(name = "trade_remain_count")
    private Integer tradeRemainCount;

    protected TrackedItem() {
    }

    public TrackedItem(String externalItemId, String displayName, String category) {
        this(externalItemId, displayName, category, null, null, null);
    }

    public TrackedItem(String externalItemId, String displayName, String category,
                       String iconUrl, String itemGroup, String roleGroup) {
        this(externalItemId, displayName, category, iconUrl, itemGroup, roleGroup, null);
    }

    public TrackedItem(String externalItemId, String displayName, String category,
                       String iconUrl, String itemGroup, String roleGroup, Integer tradeRemainCount) {
        this.tradeRemainCount = tradeRemainCount;
        this.externalItemId = externalItemId;
        this.displayName = displayName;
        this.category = category;
        this.iconUrl = iconUrl;
        this.itemGroup = itemGroup;
        this.roleGroup = roleGroup;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
    }

    public Long getId() {
        return id;
    }

    public Integer getTradeRemainCount() {
        return tradeRemainCount;
    }

    public String getExternalItemId() {
        return externalItemId;
    }

    public void setExternalItemId(String externalItemId) {
        this.externalItemId = externalItemId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public String getIconUrl() {
        return iconUrl;
    }

    public String getItemGroup() {
        return itemGroup;
    }

    public String getRoleGroup() {
        return roleGroup;
    }
}
