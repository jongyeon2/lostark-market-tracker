package com.lostark.tracker.item.service;

import com.lostark.tracker.item.domain.TrackedItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 항목이 하나만 달라도 알아채야 한다. 비교에서 빠진 항목은 명단을 고쳐도 조용히 반영되지 않는다. */
class CatalogItemTest {

    private static final CatalogItem ENTRY = new CatalogItem("1", null, "이름", "50010", "아이콘", "성장재료", "MATERIAL");

    @Test
    void reportsEachFieldThatDiffers() {
        assertThat(ENTRY.differencesFrom(item("이름", "50010", "아이콘", "성장재료", "MATERIAL"))).isEmpty();
        assertThat(ENTRY.differencesFrom(item("다름", "50010", "아이콘", "성장재료", "MATERIAL"))).containsExactly("name");
        assertThat(ENTRY.differencesFrom(item("이름", "다름", "아이콘", "성장재료", "MATERIAL"))).containsExactly("category");
        assertThat(ENTRY.differencesFrom(item("이름", "50010", null, "성장재료", "MATERIAL"))).containsExactly("icon");
        assertThat(ENTRY.differencesFrom(item("이름", "50010", "아이콘", "다름", "MATERIAL"))).containsExactly("group");
        assertThat(ENTRY.differencesFrom(item("이름", "50010", "아이콘", "성장재료", null))).containsExactly("role");
    }

    @Test
    void reportsAStoppedItemAndMatchesAfterApplying() {
        TrackedItem stopped = item("다름", "50010", "아이콘", "성장재료", "MATERIAL");
        stopped.setActive(false);
        assertThat(ENTRY.differencesFrom(stopped)).containsExactly("resume", "name");

        ENTRY.applyTo(stopped);

        assertThat(ENTRY.differencesFrom(stopped)).isEmpty();
    }

    private static TrackedItem item(String name, String category, String icon, String group, String role) {
        return new TrackedItem("1", name, category, icon, group, role);
    }
}
