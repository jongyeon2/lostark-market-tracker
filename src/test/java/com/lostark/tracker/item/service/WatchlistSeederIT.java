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
 * {@link WatchlistSeeder}가 워치리스트를 Phase 12 + 17.1 + 21 + quick-260714 스파이크로 확인해 선별한 88종(2부
 * 이후: 1부 재련 29품목 제거 + 2부 17 추가 + 에스더의 기운 2 + 주문서 45)으로 교체하고(SEED-01, v1.5 MKT-02 +
 * quick-260811 전율), {@link SyntheticDemoData}가 키나 네트워크 없이 그 새 품목들의 합성 이력을 채운다는
 * 것(SEED-02)을 증명한다. 모두 Testcontainers에서 실행한다.
 *
 * <p>{@code WatchlistSeeder}가 비활성인({@code @Profile({dev,seed,prod})}) {@code test} 프로필에서 실행된다. 그래서
 * 주입받은 리포지토리로 시더를 직접 만들어 {@code run(null)}을 호출한다. 프로필을 조작하지 않고 완전히 통제되며,
 * 외부 API를 건드리지 않아 키가 필요 없다. {@code SyntheticDemoData}는 프로필이 없는 일반 {@code @Component}라
 * 그대로 주입받는다. 새 품목을 받아들이는 데 그 소스를 한 줄도(0 changes) 바꿀 필요가 없다는 근거가 이
 * IT다({@code findByActiveTrue()}를 읽는다).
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

    // clean()에서 테스트마다 고정된 시계로 생성해 seed()의 10분 격자 타임스탬프를 결정적으로 만든다. 실제 시계의
    // now()를 쓰면 첫 seed()(88품목 × 1,152틱 ≈ 10만 건 삽입)와 두 번째 seed()가 10분 격자 경계를 걸칠 수 있다
    // → 타임스탬프가 달라짐 → 멱등성이 깨짐(불안정한 테스트). 운영에서는 부팅 때 seed()를 한 번만 호출하므로, 시계 고정은
    // 테스트만을 위한 장치이고 제품 동작은 바뀌지 않는다.
    private SyntheticDemoData syntheticDemoData;

    private WatchlistSeeder seeder;

    @BeforeEach
    void clean() {
        // FK 순서: 자식 스냅샷 먼저, 그다음 품목, 그다음 이벤트(조회 IT와 동일).
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
        gameEventRepository.deleteAll();
        seeder = new WatchlistSeeder(trackedItemRepository);
        // 한 테스트의 모든 seed() 호출이 공유하는 고정 시각(10분 격자에서 벗어나 있음 → 12:00으로 내림). 그래서 두
        // 번째 seed()는 실제 시각과 관계없이 정말로 아무 일도 하지 않는다.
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

        // 모든 항목은 CDN 경로로 시작하는 아이콘과 정해진 품목 그룹 중 하나를 갖는다.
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

        // 서포터 각인서 표본: 각인서 공용 그림, SUPPORT/각인서, 카테고리 40000.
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

        // 두 번째 실행은 (external_item_id, trade_remain_count)로 upsert하므로 중복 삽입이 없다.
        seeder.run(null);
        assertThat(trackedItemRepository.count()).isEqualTo(88);
    }

    @Test
    void syntheticDemoDataSnapshotsNewItemsKeylessAndIdempotent() {
        // SEED-02: 새로 선별한 품목은 SyntheticDemoData의 소스를 전혀 바꾸지 않아도 findByActiveTrue()를 통해
        // 반영된다. 이 테스트가 그 증명이다.
        seeder.run(null);

        syntheticDemoData.seed();
        long afterFirst = priceSnapshotRepository.count();
        assertThat(afterFirst).isPositive();

        // 최초 워치리스트 이후에 추가한 품목(v1.5 아크그리드젬)에도 합성 스냅샷이 있다.
        TrackedItem newItem = trackedItemRepository.findByExternalItemId("67400003").orElseThrow();
        assertThat(priceSnapshotRepository.findTopByTrackedItem_IdOrderByCollectedAtDesc(newItem.getId()))
                .isPresent();

        // 두 번째 seed()는 멱등이다. 틱별 existsBy 가드 덕분에 아무 일도 하지 않는다.
        syntheticDemoData.seed();
        assertThat(priceSnapshotRepository.count()).isEqualTo(afterFirst);
    }
}
