package com.lostark.tracker.item.service;

import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Seeds the curated watchlist into {@code tracked_item} on startup (D-01/D-02). Idempotent: each
 * entry is upserted by {@code external_item_id}, so re-running adds no duplicates. Active only
 * under the {@code dev}/{@code seed} profiles — never under {@code test} (integration tests insert
 * their own fixtures).
 *
 * <p>Each entry maps to a {@code POST /markets/items} call as (CategoryCode = {@code category},
 * ItemName = {@code displayName}); the response is matched back by {@code Id == externalItemId}
 * (D-05). So {@code category} holds the numeric leaf CategoryCode, NOT a label.
 *
 * <p>Beyond the collection identity, each entry carries the read-path enrichment locked by the
 * Phase 12 + 17.1 + 21 + quick-260714 API spikes (12-/17.1-/21-SPIKE-FINDINGS.md): {@code iconUrl}
 * (CDN base + measured filename), {@code itemGroup} (성장재료/생활재료/보석/주문서/아크그리드젬/각인서 — 1부 재련 그룹은 2부 개편으로 제거, V10),
 * and {@code roleGroup} ({@code MATERIAL}/{@code DEALER}/{@code SUPPORT}). All 88 entries below carry
 * a real, spike-verified {@code Id} and {@code Icon} — no placeholders. The 18 relic engraving recipes
 * share {@code use_9_25.png} (grade-single glyph, not per-engraving), so Phase 14 always labels them by
 * name (D-06); the 35 materials carry distinct icons except the 재련보조 업화·전율 groups (야금술/재봉술 업화
 * [15-18]·[19-20]·전율 [12-15]·[16-19] share use_12_218/219 — labeled by name). NOTE(domain, quick-260714): item_group=상급재련은 상급 재련
 * 전용 재료(장인의 야금술/재봉술 1~4단계)만; 업화 계열은 일반 재련 성공률 보조, 숨결은 상급·일반 겸용이라 둘 다
 * item_group=재련보조로 분류한다.
 *
 * <p>This seeder writes only public metadata (Id / name / CategoryCode / iconUrl / group) — never a
 * key, account identifier, or price (SEED-04).
 *
 * <p>{@code prod} is included (Phase 18) so the live deployment seeds the 49-item watchlist too —
 * real collection needs targets. Unlike {@code seed}, {@code prod} does NOT run SeedDataRunner
 * ({@code @Profile("seed")}), so production accrues real prices only, never synthetic snapshots.
 */
@Component
@Profile({"dev", "seed", "prod"})
@Order(1) // Run BEFORE SeedDataRunner(@Order(2)) so active items exist when the synthetic seeder reads them.
public class WatchlistSeeder implements ApplicationRunner {

    /** Icon CDN base from the Phase 12 spike (12-SPIKE-FINDINGS.md (b)); each iconUrl = base + filename. */
    private static final String ICON_ROOT = "https://cdn-lostark.game.onstove.com/efui_iconatlas/";
    private static final String ICON_BASE = ICON_ROOT + "use/";

    /**
     * A watchlist entry: stable Id, display name (ItemName filter), leaf CategoryCode, plus the
     * spike-locked enrichment (icon URL, item group, role group).
     */
    private record SeedItem(String externalItemId, String displayName, String category,
                            String iconUrl, String itemGroup, String roleGroup, Integer tradeRemainCount) {
        /** 거래 조건 구분이 없는 일반 품목. */
        SeedItem(String externalItemId, String displayName, String category,
                 String iconUrl, String itemGroup, String roleGroup) {
            this(externalItemId, displayName, category, iconUrl, itemGroup, roleGroup, null);
        }
    }

    /*
      2부 마력 주입 주문서 45 = 1~5등급 × 목걸이·귀걸이·반지 × 거래 조건 3종(TradeRemainCount 0/1/2, V11).
      스파이크 실측(part2-domain.md §6.2): Id = 부위 base + (등급-1), 아이콘 = use_15_{부위 base + (등급-1)}.
        목걸이 66112730~34 / 250010 / use_15_164~168 · 귀걸이 66112740~44 / 250020 / use_15_170~174
        반지   66112750~54 / 250030 / use_15_176~180
      같은 Id·이름의 세 조건은 수집 때 한 번의 검색을 공유한다(ItemFetchService.fetchGroup).
      6등급 이하는 가치가 거의 없어 제외(사용자 인터뷰 2026-12-28).
    */
    private static List<SeedItem> scrolls() {
        record Part(String name, int idBase, String category, int iconBase) {
        }
        List<Part> parts = List.of(
                new Part("목걸이", 66112730, "250010", 164),
                new Part("귀걸이", 66112740, "250020", 170),
                new Part("반지", 66112750, "250030", 176));
        List<SeedItem> out = new ArrayList<>();
        for (Part part : parts) {
            for (int grade = 1; grade <= 5; grade++) {
                for (int trade = 0; trade <= 2; trade++) {
                    out.add(new SeedItem(String.valueOf(part.idBase() + grade - 1),
                            grade + "등급 " + part.name() + " 마력 주입 주문서", part.category(),
                            ICON_BASE + "use_15_" + (part.iconBase() + grade - 1) + ".png",
                            "주문서", "MATERIAL", trade));
                }
            }
        }
        return out;
    }

    // WATCHLIST = CURATED 43 + scrolls() 45 = 88. CURATED — spike-verified curation of 43: 1부 24 kept (12-/17.1-/21-/22b-/quick-260714-/quick-260811-SPIKE-FINDINGS,
    // minus the 29 1부 재련 items removed by 2부 — V10) + 2부 17 (docs/renewal/part2-domain.md §6.2).
    // 23 materials (성장재료 8 + 에스더의 기운 2[거래 조건별] + 생활재료 1 + 보석 6 + 아크그리드젬 6) + 13 dealer
    // + 7 supporter engravings. Current T4 meta — high-volatility, high-value 스펙업 picks across all 3 role groups —
    // judgment, not a dump.
    private static final List<SeedItem> CURATED = List.of(
            // 2부(2026-12-23) 개편으로 1부 재련 계열 29품목(재련재료 11 · 상급재련 8 · 재련보조 10)은 게임에서
            //   제거·교체돼 시더에서 뺐다. 기존 DB 행은 V10이 active=false로 비활성화(삭제 아님 — 1부 시세 기록 아카이브용).
            //   2부 재련 재료는 스파이크로 Id를 실측한 뒤 추가한다(docs/renewal/part2-domain.md §6).
            // ── 2부(2026-12-23) 신규 17 — docs/renewal/part2-domain.md §6.2 스파이크 실측 Id·icon·category.
            // 성장재료 8 (category=50010 슬롯 성장 재료, item_group=성장재료). 1부 '재련재료' 그룹명을 재사용하지
            //   않는다 — V10이 그 그룹을 1부로 정의해 비활성화했고, 1부 아카이브가 그룹으로 1부/2부를 가르기 때문.
            new SeedItem("66420011", "생명의 파괴석", "50010", ICON_BASE + "use_15_232.png", "성장재료", "MATERIAL"),
            new SeedItem("66420012", "생명의 수호석", "50010", ICON_BASE + "use_15_233.png", "성장재료", "MATERIAL"),
            new SeedItem("66420015", "루멘테르 융화 재료", "50010", ICON_BASE + "use_15_163.png", "성장재료", "MATERIAL"),
            new SeedItem("66420013", "위대한 불씨", "50010", ICON_BASE + "use_15_78.png", "성장재료", "MATERIAL"),
            new SeedItem("66420014", "위대한 바늘", "50010", ICON_BASE + "use_15_79.png", "성장재료", "MATERIAL"),
            new SeedItem("66420001", "장신구 마력핵", "50010", ICON_BASE + "use_15_235.png", "성장재료", "MATERIAL"),
            new SeedItem("66420003", "보구 마력핵", "50010", ICON_BASE + "use_15_234.png", "성장재료", "MATERIAL"),
            new SeedItem("66112802", "운명의 성장 주화 I", "50010", ICON_BASE + "use_15_211.png", "성장재료", "MATERIAL"),
            // 에스더의 기운 (51100 무기 진화 재료, 에스더 등급) — 주문서처럼 거래 조건별 품목(0 = 구매 후 불가 / 1 = 1회 가능).
            new SeedItem("66150010", "에스더의 기운", "51100", ICON_BASE + "use_10_81.png", "성장재료", "MATERIAL", 0),
            new SeedItem("66150010", "에스더의 기운", "51100", ICON_BASE + "use_10_81.png", "성장재료", "MATERIAL", 1),
            // 생활재료 1 (category=90000 생활). API 이름은 끝에 공백이 있는 "생명의 결정 " — ItemName은 부분 일치라
            //   공백 없이 검색해도 되고 매칭은 Id로 한다(D-05). BundleCount=100 → 가격은 100개 묶음 기준. 아이콘은 use/가 아닌 lifelevel/.
            new SeedItem("6899001", "생명의 결정", "90000", ICON_ROOT + "lifelevel/lifelevel_02_115.png", "생활재료", "MATERIAL"),
            // 보석 6 (category=210000). 2부에 거래소로 이관되어 Id·최저가·Stats[]가 있는 일반 품목이 됐다 —
            //   1부 경매장 gem 파이프라인(gem.enabled=false) 대신 일반 수집으로 시계열을 쌓는다. 계열 구분 없음(레벨만).
            new SeedItem("65043070", "7레벨 광휘의 보석", "210000", ICON_BASE + "use_13_52.png", "보석", "MATERIAL"),
            new SeedItem("65043080", "8레벨 광휘의 보석", "210000", ICON_BASE + "use_13_53.png", "보석", "MATERIAL"),
            new SeedItem("65043090", "9레벨 광휘의 보석", "210000", ICON_BASE + "use_13_54.png", "보석", "MATERIAL"),
            new SeedItem("65043100", "10레벨 광휘의 보석", "210000", ICON_BASE + "use_13_55.png", "보석", "MATERIAL"),
            new SeedItem("65043110", "11레벨 성휘의 보석", "210000", ICON_BASE + "use_15_238.png", "보석", "MATERIAL"),
            new SeedItem("65043120", "12레벨 성휘의 보석", "210000", ICON_BASE + "use_15_239.png", "보석", "MATERIAL"),
            // 아크그리드 젬 6 (category=230000, item_group=아크그리드젬, 영웅 등급) — 질서 3 + 혼돈 3. 거래소에서 거래(경매장 아님).
            new SeedItem("67400003", "질서의 젬 : 안정", "230000", ICON_BASE + "use_13_110.png", "아크그리드젬", "MATERIAL"),
            new SeedItem("67400103", "질서의 젬 : 견고", "230000", ICON_BASE + "use_13_111.png", "아크그리드젬", "MATERIAL"),
            new SeedItem("67400203", "질서의 젬 : 불변", "230000", ICON_BASE + "use_13_112.png", "아크그리드젬", "MATERIAL"),
            new SeedItem("67410303", "혼돈의 젬 : 침식", "230000", ICON_BASE + "use_13_113.png", "아크그리드젬", "MATERIAL"),
            new SeedItem("67410403", "혼돈의 젬 : 왜곡", "230000", ICON_BASE + "use_13_114.png", "아크그리드젬", "MATERIAL"),
            new SeedItem("67410503", "혼돈의 젬 : 붕괴", "230000", ICON_BASE + "use_13_115.png", "아크그리드젬", "MATERIAL"),
            // 딜러 각인서 11 (role_group=DEALER, item_group=각인서, category=40000, Grade=유물) — all use_9_25.png.
            new SeedItem("65200505", "유물 원한 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            new SeedItem("65201005", "유물 예리한 둔기 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            new SeedItem("65202805", "유물 저주받은 인형 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            new SeedItem("65203905", "유물 아드레날린 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            new SeedItem("65203705", "유물 타격의 대가 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            new SeedItem("65203005", "유물 기습의 대가 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            new SeedItem("65203305", "유물 돌격대장 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            new SeedItem("65201505", "유물 결투의 대가 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            new SeedItem("65203505", "유물 질량 증가 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            new SeedItem("65200605", "유물 슈퍼 차지 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            new SeedItem("65203205", "유물 바리케이드 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            // 2부 신규 딜러 각인서 2 (사용자 인터뷰 2026-12-28): 정밀 단도 — 2부부터 팔찌·장신구에서 치명타 적중률을
            //   못 챙겨 수요 발생 / 속전속결 — 신규 직업 트레이서의 드로우 기술용.
            new SeedItem("65204305", "유물 정밀 단도 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            new SeedItem("65204005", "유물 속전속결 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "DEALER"),
            // 서포터 각인서 7 (role_group=SUPPORT, item_group=각인서, category=40000, Grade=유물) — all use_9_25.png.
            new SeedItem("65203405", "유물 각성 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "SUPPORT"),
            new SeedItem("65204105", "유물 전문의 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "SUPPORT"),
            new SeedItem("65200805", "유물 구슬동자 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "SUPPORT"),
            new SeedItem("65203105", "유물 마나의 흐름 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "SUPPORT"),
            new SeedItem("65202205", "유물 폭발물 전문가 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "SUPPORT"),
            new SeedItem("65201705", "유물 분쇄의 주먹 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "SUPPORT"),
            new SeedItem("65202105", "유물 중갑 착용 각인서", "40000", ICON_BASE + "use_9_25.png", "각인서", "SUPPORT")
    );

    private static final List<SeedItem> WATCHLIST = Stream.concat(CURATED.stream(), scrolls().stream()).toList();

    private final TrackedItemRepository trackedItemRepository;

    public WatchlistSeeder(TrackedItemRepository trackedItemRepository) {
        this.trackedItemRepository = trackedItemRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        for (SeedItem seed : WATCHLIST) {
            // Idempotent upsert by (external_item_id, trade_remain_count) — V11: insert when absent, otherwise
            // leave existing (Phase 4 admin CRUD owns later edits — the seeder must not clobber manual changes).
            trackedItemRepository.findByExternalItemIdAndTradeRemainCount(seed.externalItemId(), seed.tradeRemainCount())
                    .orElseGet(() -> trackedItemRepository.save(new TrackedItem(
                            seed.externalItemId(), seed.displayName(), seed.category(),
                            seed.iconUrl(), seed.itemGroup(), seed.roleGroup(), seed.tradeRemainCount())));
        }
    }
}
