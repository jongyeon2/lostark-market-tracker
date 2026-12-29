package com.lostark.tracker.item.service;

import com.lostark.tracker.item.domain.TrackedItem;

import java.util.ArrayList;
import java.util.List;

/** 명단에 적힌 품목 하나(거래 조건까지 펼친 뒤). {@code tradeRemainCount}가 null이면 일반 품목이다. */
record CatalogItem(String externalItemId, Integer tradeRemainCount, String displayName, String category,
                   String iconUrl, String itemGroup, String roleGroup) {

    /** 품목의 식별자(V11). 이 값이 같아야 같은 품목이다. */
    record Key(String externalItemId, Integer tradeRemainCount) {

        static Key of(TrackedItem item) {
            return new Key(item.getExternalItemId(), item.getTradeRemainCount());
        }
    }

    Key key() {
        return new Key(externalItemId, tradeRemainCount);
    }

    TrackedItem toNewItem() {
        return new TrackedItem(externalItemId, displayName, category, iconUrl, itemGroup, roleGroup, tradeRemainCount);
    }

    /** DB의 품목과 다른 항목 이름. 멈춰 있어 다시 켜야 하면 {@code resume}이 들어간다. 같으면 빈 목록이다. */
    List<String> differencesFrom(TrackedItem item) {
        List<String> differences = new ArrayList<>();
        if (!item.isActive()) {
            differences.add("resume");
        }
        if (!displayName.equals(item.getDisplayName())) {
            differences.add("name");
        }
        if (!category.equals(item.getCategory())) {
            differences.add("category");
        }
        if (!iconUrl.equals(item.getIconUrl())) {
            differences.add("icon");
        }
        if (!itemGroup.equals(item.getItemGroup())) {
            differences.add("group");
        }
        if (!roleGroup.equals(item.getRoleGroup())) {
            differences.add("role");
        }
        return differences;
    }

    void applyTo(TrackedItem item) {
        item.applyCatalog(displayName, category, iconUrl, itemGroup, roleGroup);
    }
}
