package com.lostark.tracker.item.service;

import com.lostark.tracker.item.domain.TrackedItem;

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
}
