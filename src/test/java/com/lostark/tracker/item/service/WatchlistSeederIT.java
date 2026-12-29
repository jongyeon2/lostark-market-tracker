package com.lostark.tracker.item.service;

import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.seed.SyntheticDemoData;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves the {@link WatchlistSeeder} replaces the watchlist with the Phase 12 + 17.1 + 21 + quick-260714
 * spike-verified curation of 88 (2부 이후: 1부 재련 29품목 제거 + 2부 17 추가 + 에스더의 기운 2 + 주문서 45) (SEED-01, v1.5 MKT-02 + quick-260811 전율) and that {@link SyntheticDemoData} populates synthetic
 * history for the resulting new items WITHOUT a key or network (SEED-02) — all on Testcontainers.
 *
 * <p>Runs under the {@code test} profile, where {@code WatchlistSeeder} is inactive
 * ({@code @Profile({dev,seed})}). The test therefore constructs the seeder directly against the
 * autowired repository and drives {@code run(null)} — fully controlled, no profile gymnastics, and
 * it never touches the external API (no key required). {@code SyntheticDemoData} is a plain
 * {@code @Component} (no profile), so it is autowired as-is; this IT is the evidence that its source
 * needs 0 changes to absorb the new items (it reads {@code findByActiveTrue()}).
 */
@SpringBootTest
@ActiveProfiles("test")
class WatchlistSeederIT extends PostgresRedisContainers {

    private static final String ICON_ROOT = "https://cdn-lostark.game.onstove.com/efui_iconatlas/";
    private static final String ICON_BASE = ICON_ROOT + "use/";

    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    CollectionRunRepository collectionRunRepository;

    // Constructed per-test in clean() with a FIXED clock so seed()'s 10-minute-grid timestamps are
    // deterministic. With a wall-clock now(), the first seed() (25k inserts, tens of seconds) and the
    // second could straddle a 10-min grid boundary → different timestamps → broken idempotency (flaky).
    // Prod calls seed() once at boot, so pinning the clock is a test-only seam, not a product change.
    private SyntheticDemoData syntheticDemoData;

    private WatchlistSeeder seeder;

    @BeforeEach
    void clean() {
        // FK order: child snapshots first, then items, then events (mirrors the read ITs).
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
        gameEventRepository.deleteAll();
        seeder = new WatchlistSeeder(trackedItemRepository);
        // Fixed instant (off the 10-min grid → floors to 12:00) shared by every seed() call in a test,
        // so a second seed() is a true no-op regardless of wall-clock time.
        syntheticDemoData = new SyntheticDemoData(trackedItemRepository, priceSnapshotRepository,
                gameEventRepository, collectionRunRepository,
                Clock.fixed(Instant.parse("2026-07-01T12:05:00Z"), ZoneOffset.UTC));
    }

    @Test
    void seedsCurationOf88WithRoleDistributionAndEnrichment() {
        seeder.run(null);

        List<TrackedItem> items = trackedItemRepository.findByActiveTrue();
        assertThat(items).hasSize(88);

        Map<String, Long> byRole = items.stream()
                .collect(Collectors.groupingBy(TrackedItem::getRoleGroup, Collectors.counting()));
        // 2부(2026-12-23): 1부 재련 29품목 제거(V10) + 2부 17 추가(part2-domain.md §6.2).
        // MATERIAL = 성장재료 10(에스더의 기운 거래 조건 2종 포함) + 생활재료 1 + 보석 6 + 아크그리드젬 6 + 주문서 45 = 68,
        // DEALER = 11 + 정밀 단도·속전속결 2 = 13.
        assertThat(byRole).containsEntry("MATERIAL", 68L)
                .containsEntry("DEALER", 13L)
                .containsEntry("SUPPORT", 7L);

        // Every entry carries CDN-prefixed enrichment from one of the item groups.
        assertThat(items).allSatisfy(item -> {
            assertThat(item.getIconUrl()).startsWith(ICON_ROOT); // 생명의 결정만 use/가 아닌 lifelevel/
            assertThat(item.getItemGroup()).isIn("성장재료", "생활재료", "보석", "주문서", "아크그리드젬", "각인서");
        });

        // 1부 재련 그룹은 시더가 더 이상 만들지 않는다 — 새 환경(dev/seed)에서 죽은 품목이 다시 수집 대상이 되지 않게.
        Map<String, Long> byGroup = items.stream()
                .collect(Collectors.groupingBy(TrackedItem::getItemGroup, Collectors.counting()));
        assertThat(byGroup).doesNotContainKeys("강화재료", "재련재료", "상급재련", "재련보조")
                .containsEntry("성장재료", 10L)
                .containsEntry("주문서", 45L)
                .containsEntry("생활재료", 1L)
                .containsEntry("보석", 6L)
                .containsEntry("아크그리드젬", 6L)
                .containsEntry("각인서", 20L);

        // 거래 조건 구분이 없는 일반 품목만 Id로 색인(주문서·에스더의 기운은 같은 Id에 여러 행 — 아래에서 따로 검증).
        Map<String, TrackedItem> byId = items.stream()
                .filter(i -> i.getTradeRemainCount() == null)
                .collect(Collectors.toMap(TrackedItem::getExternalItemId, Function.identity()));

        // 2부 보석: 거래소 일반 품목(category 210000, MATERIAL/보석) — 1부 경매장 gem 파이프라인 대체.
        TrackedItem radiant = byId.get("65043100");
        assertThat(radiant).isNotNull();
        assertThat(radiant.getDisplayName()).isEqualTo("10레벨 광휘의 보석");
        assertThat(radiant.getIconUrl()).isEqualTo(ICON_BASE + "use_13_55.png");
        assertThat(radiant.getItemGroup()).isEqualTo("보석");
        assertThat(radiant.getCategory()).isEqualTo("210000");

        // 2부 성장재료: 생명의 파괴석(category 50010).
        TrackedItem destruction = byId.get("66420011");
        assertThat(destruction).isNotNull();
        assertThat(destruction.getDisplayName()).isEqualTo("생명의 파괴석");
        assertThat(destruction.getItemGroup()).isEqualTo("성장재료");
        assertThat(destruction.getCategory()).isEqualTo("50010");

        // 생명의 결정: 생활(90000), 아이콘 경로가 lifelevel/ — ICON_BASE(use/) 밖.
        TrackedItem lifeCrystal = byId.get("6899001");
        assertThat(lifeCrystal).isNotNull();
        assertThat(lifeCrystal.getIconUrl()).isEqualTo(ICON_ROOT + "lifelevel/lifelevel_02_115.png");
        assertThat(lifeCrystal.getItemGroup()).isEqualTo("생활재료");
        assertThat(lifeCrystal.getCategory()).isEqualTo("90000");

        // 2부 신규 딜러 각인서.
        assertThat(byId.get("65204305").getDisplayName()).isEqualTo("유물 정밀 단도 각인서");
        assertThat(byId.get("65204305").getRoleGroup()).isEqualTo("DEALER");
        assertThat(byId.get("65204005").getDisplayName()).isEqualTo("유물 속전속결 각인서");

        // Sample supporter engraving: shared engraving glyph, SUPPORT/각인서, category 40000.
        TrackedItem supporter = byId.get("65203405");
        assertThat(supporter).isNotNull();
        assertThat(supporter.getIconUrl()).isEqualTo(ICON_BASE + "use_9_25.png");
        assertThat(supporter.getItemGroup()).isEqualTo("각인서");
        assertThat(supporter.getRoleGroup()).isEqualTo("SUPPORT");
        assertThat(supporter.getCategory()).isEqualTo("40000");

        // Sample 아크그리드 젬 (v1.5 MKT-02): 거래소(230000)·MATERIAL·아크그리드젬, 영웅 등급.
        TrackedItem gem = byId.get("67400003");
        assertThat(gem).isNotNull();
        assertThat(gem.getDisplayName()).isEqualTo("질서의 젬 : 안정");
        assertThat(gem.getIconUrl()).isEqualTo(ICON_BASE + "use_13_110.png");
        assertThat(gem.getItemGroup()).isEqualTo("아크그리드젬");
        assertThat(gem.getRoleGroup()).isEqualTo("MATERIAL");
        assertThat(gem.getCategory()).isEqualTo("230000");

        // V11 거래 조건별 품목: 주문서 15 Id × 거래 조건 0/1/2, 에스더의 기운 1 Id × 0/1.
        Map<String, List<Integer>> tradeConditions = items.stream()
                .filter(i -> i.getTradeRemainCount() != null)
                .collect(Collectors.groupingBy(TrackedItem::getExternalItemId,
                        Collectors.mapping(TrackedItem::getTradeRemainCount, Collectors.toList())));
        assertThat(tradeConditions).hasSize(16);
        assertThat(tradeConditions.get("66150010")).containsExactlyInAnyOrder(0, 1);
        assertThat(tradeConditions).allSatisfy((id, trades) -> {
            if (!id.equals("66150010")) {
                assertThat(trades).containsExactlyInAnyOrder(0, 1, 2);
            }
        });

        // 주문서 Id·이름·카테고리·아이콘 규칙(part2-domain.md §6.2): 부위 base + (등급-1).
        TrackedItem ring5 = items.stream()
                .filter(i -> i.getExternalItemId().equals("66112754") && Integer.valueOf(2).equals(i.getTradeRemainCount()))
                .findFirst().orElseThrow();
        assertThat(ring5.getDisplayName()).isEqualTo("5등급 반지 마력 주입 주문서");
        assertThat(ring5.getCategory()).isEqualTo("250030");
        assertThat(ring5.getIconUrl()).isEqualTo(ICON_BASE + "use_15_180.png");
        assertThat(ring5.getItemGroup()).isEqualTo("주문서");
        TrackedItem necklace1 = items.stream()
                .filter(i -> i.getExternalItemId().equals("66112730") && Integer.valueOf(0).equals(i.getTradeRemainCount()))
                .findFirst().orElseThrow();
        assertThat(necklace1.getDisplayName()).isEqualTo("1등급 목걸이 마력 주입 주문서");
        assertThat(necklace1.getCategory()).isEqualTo("250010");
        assertThat(necklace1.getIconUrl()).isEqualTo(ICON_BASE + "use_15_164.png");
    }

    @Test
    void seederIsIdempotentByExternalItemId() {
        seeder.run(null);
        assertThat(trackedItemRepository.count()).isEqualTo(88);

        // A second pass upserts by (external_item_id, trade_remain_count) — no duplicate inserts.
        seeder.run(null);
        assertThat(trackedItemRepository.count()).isEqualTo(88);
    }

    @Test
    void syntheticDemoDataSnapshotsNewItemsKeylessAndIdempotent() {
        // SEED-02: the new curated items flow into SyntheticDemoData via findByActiveTrue() with
        // ZERO changes to its source — this test is that proof.
        seeder.run(null);

        syntheticDemoData.seed();
        long afterFirst = priceSnapshotRepository.count();
        assertThat(afterFirst).isPositive();

        // A curated item added after the original watchlist (v1.5 아크그리드젬) has synthetic snapshots.
        TrackedItem newItem = trackedItemRepository.findByExternalItemId("67400003").orElseThrow();
        assertThat(priceSnapshotRepository.findTopByTrackedItem_IdOrderByCollectedAtDesc(newItem.getId()))
                .isPresent();

        // Second seed() is idempotent: per-tick existsBy guard makes it a no-op.
        syntheticDemoData.seed();
        assertThat(priceSnapshotRepository.count()).isEqualTo(afterFirst);
    }
}
