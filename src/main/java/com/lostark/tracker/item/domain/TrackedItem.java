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
import java.util.Objects;

/**
 * 워치리스트에 있는 거래 가능 품목. 외부 API에서는 {@code externalItemId}와 사람이 읽는 {@code displayName}으로
 * 식별한다(DATA-03).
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

    // 조회 경로용 부가 정보(V4, v1.2): 화면 표시에만 쓰는 nullable 필드. 값은 명단(catalog/watchlist.yml)이 정한다.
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

    /**
     * 명단에 적힌 값으로 맞추고 수집을 켠다(CatalogReconciler). 식별자(Id, 거래 조건)는 바꾸지 않으므로 쌓인 시세가
     * 그대로 이어진다.
     *
     * @return 바뀐 것이 있으면 true
     */
    public boolean applyCatalog(String displayName, String category, String iconUrl, String itemGroup,
                                String roleGroup) {
        boolean same = active
                && Objects.equals(this.displayName, displayName)
                && Objects.equals(this.category, category)
                && Objects.equals(this.iconUrl, iconUrl)
                && Objects.equals(this.itemGroup, itemGroup)
                && Objects.equals(this.roleGroup, roleGroup);
        this.active = true;
        this.displayName = displayName;
        this.category = category;
        this.iconUrl = iconUrl;
        this.itemGroup = itemGroup;
        this.roleGroup = roleGroup;
        return !same;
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

    public String getDisplayName() {
        return displayName;
    }

    public String getCategory() {
        return category;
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
