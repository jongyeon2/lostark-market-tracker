package com.lostark.tracker.item.service;

import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.seed.SyntheticDemoData;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * {@link CatalogReconciler}가 DB를 명단에 맞추는 규칙을 실제 Postgres에서 증명한다: 명단에 있으면 수집하고, 없으면
 * 멈추고, 쌓인 시세는 지우지 않는다. 명단이 잘못됐거나 한꺼번에 많이 멈추게 되면 아무것도 바꾸지 않는다.
 *
 * <p>{@code CatalogReconciler}는 {@code test} 프로필에서 실행되지 않으므로 직접 만들어 {@code run(null)}을 호출한다.
 */
@SpringBootTest
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class CatalogReconcilerIT extends PostgresRedisContainers {

    private static final Resource REAL_WATCHLIST = new ClassPathResource("catalog/watchlist.yml");
    private static final OffsetDateTime TICK = OffsetDateTime.parse("2026-12-29T00:00:00Z");

    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    CollectionRunRepository collectionRunRepository;

    @BeforeEach
    void clean() {
        // FK 순서: 자식 스냅샷 먼저, 그다음 품목, 그다음 이벤트(조회 IT와 동일).
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
        gameEventRepository.deleteAll();
    }

    @Test
    void fillsAnEmptyDatabaseWithTheRealWatchlistAndThenChangesNothing(CapturedOutput output) {
        List<CatalogItem> watchlist = WatchlistCatalog.load(REAL_WATCHLIST);

        reconcile(REAL_WATCHLIST);

        assertThat(trackedItemRepository.findByActiveTrue())
                .extracting(TrackedItem::getExternalItemId, TrackedItem::getTradeRemainCount, TrackedItem::getDisplayName,
                        TrackedItem::getCategory, TrackedItem::getIconUrl, TrackedItem::getItemGroup, TrackedItem::getRoleGroup)
                .containsExactlyInAnyOrderElementsOf(watchlist.stream()
                        .map(i -> tuple(i.externalItemId(), i.tradeRemainCount(), i.displayName(),
                                i.category(), i.iconUrl(), i.itemGroup(), i.roleGroup()))
                        .toList());

        reconcile(REAL_WATCHLIST);

        assertThat(trackedItemRepository.count()).isEqualTo(watchlist.size());
        assertThat(output).contains("watchlist applying: " + watchlist.size() + " items (add 0, update 0, stop 0)");
    }

    @Test
    void stopsAnItemRemovedFromTheListAndResumesItWhenItReturns() {
        reconcile(yaml(line(1, "품목 하나"), line(2, "품목 둘")));
        Long id = idOf("2");
        priceSnapshotRepository.save(new PriceSnapshot(trackedItemRepository.findById(id).orElseThrow(), TICK, 100L, TICK));

        reconcile(yaml(line(1, "품목 하나")));

        assertThat(activeIds()).containsExactly("1");
        assertThat(trackedItemRepository.findById(id).orElseThrow().isActive()).isFalse();
        assertThat(priceSnapshotRepository.count()).isEqualTo(1);

        reconcile(yaml(line(1, "품목 하나"), line(2, "품목 둘")));

        assertThat(activeIds()).containsExactlyInAnyOrder("1", "2");
        assertThat(idOf("2")).isEqualTo(id); // 같은 행이라 전에 쌓은 시세가 이어진다.
    }

    @Test
    void updatesTheSameRowWhenALineChanges() {
        reconcile(yaml(line(1, "예전 이름")));
        Long id = idOf("1");

        reconcile(yaml("- {id: 1, name: 새 이름, category: 40000, group: 각인서, role: DEALER, icon: use/new.png}"));

        TrackedItem item = trackedItemRepository.findById(id).orElseThrow();
        assertThat(trackedItemRepository.count()).isEqualTo(1);
        assertThat(item.getDisplayName()).isEqualTo("새 이름");
        assertThat(item.getCategory()).isEqualTo("40000");
        assertThat(item.getItemGroup()).isEqualTo("각인서");
        assertThat(item.getRoleGroup()).isEqualTo("DEALER");
        assertThat(item.getIconUrl()).isEqualTo(WatchlistCatalog.ICON_ROOT + "use/new.png");
    }

    @Test
    void treatsTradeConditionsOfTheSameIdAsSeparateItems() {
        reconcile(yaml(line(1, "주문서", 0, 1, 2)));
        reconcile(yaml(line(1, "주문서", 0, 2)));

        assertThat(trackedItemRepository.findByActiveTrue())
                .extracting(TrackedItem::getTradeRemainCount).containsExactlyInAnyOrder(0, 2);
        assertThat(trackedItemRepository.count()).isEqualTo(3);
    }

    @Test
    void onlyReportsTheDifferenceWhenApplyIsOff(CapturedOutput output) {
        reconcile(yaml(line(1, "예전 이름"), line(2, "품목 둘")));

        reconciler(yaml(line(1, "새 이름"), line(3, "품목 셋")), 10, false).run(null);

        assertThat(output).contains("watchlist compared, not applied: 2 items (add 1, update 1, stop 1)")
                .contains("watchlist changes: add [품목 셋(3)], update [예전 이름(1) name], stop [품목 둘(2)]");
        assertThat(trackedItemRepository.findByActiveTrue())
                .extracting(TrackedItem::getDisplayName).containsExactlyInAnyOrder("예전 이름", "품목 둘");
    }

    @Test
    void changesNothingWhenTooManyItemsWouldStopAtOnce(CapturedOutput output) {
        reconcile(yaml(line(1, "예전 이름"), line(2, "품목 둘"), line(3, "품목 셋"), line(4, "품목 넷")));
        Resource shortened = yaml(line(1, "새 이름"), line(5, "품목 다섯"));

        reconciler(shortened, 2, true).run(null);

        assertThat(output).contains("it would stop 3 items at once (limit 2)");
        assertThat(trackedItemRepository.findByActiveTrue()).extracting(TrackedItem::getDisplayName)
                .containsExactlyInAnyOrder("예전 이름", "품목 둘", "품목 셋", "품목 넷");

        // 한도만큼은 멈출 수 있다. 이미 멈춘 품목은 세지 않는다.
        reconciler(shortened, 3, true).run(null);
        reconciler(shortened, 0, true).run(null);
        assertThat(trackedItemRepository.findByActiveTrue()).extracting(TrackedItem::getDisplayName)
                .containsExactlyInAnyOrder("새 이름", "품목 다섯");
    }

    @Test
    void keepsCollectingTheExistingItemsWhenTheListIsBroken(CapturedOutput output) {
        reconcile(yaml(line(1, "품목 하나"), line(2, "품목 둘")));

        reconcile(yaml());
        reconcile(yaml(line(1, "품목 하나"), "- {id: 2, name: 품목 둘}"));
        reconcile(new ClassPathResource("catalog/없는-파일.yml"));

        assertThat(output.getOut().split("watchlist not applied", -1)).hasSize(4);
        assertThat(activeIds()).containsExactlyInAnyOrder("1", "2");
    }

    @Test
    void changesNothingWhenSavingFailsHalfway(CapturedOutput output) {
        reconcile(yaml(line(1, "예전 이름")));

        // 앞의 두 줄은 저장할 수 있지만, 마지막 줄의 이름이 컬럼 길이(200자)를 넘어 실패한다.
        reconcile(yaml(line(1, "새 이름"), line(2, "품목 둘"), line(3, "가".repeat(201))));

        assertThat(output).contains("watchlist not applied");
        assertThat(trackedItemRepository.findAll())
                .extracting(TrackedItem::getDisplayName).containsExactly("예전 이름");
    }

    @Test
    void syntheticDemoDataCoversEveryItemOfTheList() {
        // SEED-02: SyntheticDemoData는 findByActiveTrue()를 읽으므로, 명단에 품목을 더해도 소스를 고칠 필요가 없다.
        reconcile(yaml(line(1, "품목 하나"), line(2, "주문서", 0, 1)));

        new SyntheticDemoData(trackedItemRepository, priceSnapshotRepository, gameEventRepository,
                collectionRunRepository, Clock.fixed(TICK.toInstant(), ZoneOffset.UTC)).seed();

        assertThat(trackedItemRepository.findByActiveTrue()).hasSize(3).allSatisfy(item ->
                assertThat(priceSnapshotRepository.findTopByTrackedItem_IdOrderByCollectedAtDesc(item.getId())).isPresent());
    }

    private void reconcile(Resource watchlist) {
        reconciler(watchlist, 10, true).run(null);
    }

    private CatalogReconciler reconciler(Resource watchlist, int maxDeactivations, boolean apply) {
        return new CatalogReconciler(trackedItemRepository, watchlist, maxDeactivations, apply);
    }

    private Long idOf(String externalItemId) {
        return trackedItemRepository.findByExternalItemId(externalItemId).orElseThrow().getId();
    }

    private List<String> activeIds() {
        return trackedItemRepository.findByActiveTrue().stream().map(TrackedItem::getExternalItemId).toList();
    }

    private static String line(int id, String name, Integer... trades) {
        return "- {id: " + id + ", name: " + name + ", category: 50010, group: 성장재료, role: MATERIAL, icon: use/a.png"
                + (trades.length == 0 ? "" : ", trades: " + List.of(trades)) + "}";
    }

    private static Resource yaml(String... lines) {
        return new ByteArrayResource(String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
    }
}
