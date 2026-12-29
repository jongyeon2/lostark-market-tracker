package com.lostark.tracker.item.service;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 기동할 때 {@code tracked_item}을 명단({@code catalog/watchlist.yml})에 맞춘다(architecture-v2.md D4). 규칙은
 * 하나다: 명단에 있으면 수집하고, 없으면 멈춘다. 멈춘 품목의 행과 시세는 지우지 않는다.
 *
 * <p>명단을 읽을 수 없거나 한 번에 너무 많은 품목이 멈추게 되면 아무것도 바꾸지 않는다. 명단이 잘못돼도 지금 돌고 있는
 * 수집은 계속되어야 하기 때문이다.
 *
 * <p>{@code catalog.apply=false}면 무엇이 바뀔지 로그로만 알리고 DB는 그대로 둔다.
 *
 * <p>{@code test} 프로필에서는 실행하지 않는다(통합 테스트는 자체 픽스처를 넣는다).
 */
@Component
@RunsOn(AppRole.WORKER)
@Profile({"dev", "seed", "prod"})
@Order(1) // SeedDataRunner(@Order(2))보다 먼저 실행해, 합성 시더가 읽을 때 활성 품목이 이미 있게 한다.
public class CatalogReconciler implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CatalogReconciler.class);

    private final TrackedItemRepository trackedItemRepository;
    private final Resource watchlist;
    private final int maxDeactivations;
    private final boolean apply;

    public CatalogReconciler(TrackedItemRepository trackedItemRepository,
                             @Value("${catalog.watchlist}") Resource watchlist,
                             @Value("${catalog.max-deactivations}") int maxDeactivations,
                             @Value("${catalog.apply}") boolean apply) {
        this.trackedItemRepository = trackedItemRepository;
        this.watchlist = watchlist;
        this.maxDeactivations = maxDeactivations;
        this.apply = apply;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            reconcile(WatchlistCatalog.load(watchlist));
        } catch (RuntimeException e) {
            log.error("watchlist not applied — collection continues with the items already in the database", e);
        }
    }

    /** 먼저 비교만 하고, 적용하기로 정해진 뒤에야 품목을 고친다. */
    private void reconcile(List<CatalogItem> catalog) {
        Map<CatalogItem.Key, TrackedItem> notInCatalog = new LinkedHashMap<>();
        trackedItemRepository.findAll().forEach(item -> notInCatalog.put(CatalogItem.Key.of(item), item));

        List<TrackedItem> added = new ArrayList<>();
        Map<CatalogItem, TrackedItem> updated = new LinkedHashMap<>();
        for (CatalogItem entry : catalog) {
            TrackedItem item = notInCatalog.remove(entry.key());
            if (item == null) {
                added.add(entry.toNewItem());
            } else if (!entry.differencesFrom(item).isEmpty()) {
                updated.put(entry, item);
            }
        }
        List<TrackedItem> deactivated = notInCatalog.values().stream().filter(TrackedItem::isActive).toList();
        if (deactivated.size() > maxDeactivations) {
            log.error("watchlist not applied — it would stop {} items at once (limit {}). If that is intended, raise "
                    + "catalog.max-deactivations: {}", deactivated.size(), maxDeactivations, names(deactivated));
            return;
        }
        log.info("watchlist {}: {} items (add {}, update {}, stop {})", apply ? "applying" : "compared, not applied",
                catalog.size(), added.size(), updated.size(), deactivated.size());
        if (!added.isEmpty() || !updated.isEmpty() || !deactivated.isEmpty()) {
            log.info("watchlist changes: add {}, update {}, stop {}", names(added),
                    updated.entrySet().stream()
                            .map(e -> name(e.getValue()) + " " + String.join("+", e.getKey().differencesFrom(e.getValue())))
                            .toList(),
                    names(deactivated));
        }
        if (!apply) {
            return;
        }

        updated.forEach(CatalogItem::applyTo);
        deactivated.forEach(item -> item.setActive(false));
        // saveAll 한 번 = 트랜잭션 하나. 도중에 실패하면 일부만 바뀌지 않고 모두 되돌아간다.
        List<TrackedItem> changed = new ArrayList<>(added);
        changed.addAll(updated.values());
        changed.addAll(deactivated);
        trackedItemRepository.saveAll(changed);
    }

    private static List<String> names(List<TrackedItem> items) {
        return items.stream().map(CatalogReconciler::name).toList();
    }

    private static String name(TrackedItem item) {
        return item.getDisplayName() + "(" + item.getExternalItemId()
                + (item.getTradeRemainCount() == null ? "" : "/" + item.getTradeRemainCount()) + ")";
    }
}
