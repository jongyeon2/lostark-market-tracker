package com.lostark.tracker.collect;

import com.lostark.tracker.backfill.BackfillCaptureService;
import com.lostark.tracker.cache.LatestPriceCache;
import com.lostark.tracker.domain.CollectionRun;
import com.lostark.tracker.domain.PriceSnapshot;
import com.lostark.tracker.domain.TrackedItem;
import com.lostark.tracker.health.CollectionHeartbeat;
import com.lostark.tracker.repository.CollectionRunRepository;
import com.lostark.tracker.repository.PriceSnapshotRepository;
import com.lostark.tracker.repository.TrackedItemRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * The scheduled collection tick (COLL-01/02). Every {@code fixedDelay} (10 min — fixedDelay so a
 * tick never overlaps the previous one) it: opens a {@code collection_run} (RUNNING), computes one
 * tick-normalized {@code collected_at} shared by the whole tick (D-15), fans out one async fetch
 * per active item through {@link ItemFetchService}, and awaits them with {@code allOf().get(...)}
 * under a per-call timeout AND an overall timeout below the tick interval (D-07 — the one CRITICAL
 * failure mode). Only successful results are persisted (idempotently, UNIQUE — D-16); a slow or
 * failed item writes no snapshot and is reflected only in the run counts. Finally it finalizes the
 * run with counts + a count-based status (refined further in 02-03).
 */
@Component
public class PriceCollector {

    private static final Logger log = LoggerFactory.getLogger(PriceCollector.class);

    private record ItemFuture(TrackedItem item, CompletableFuture<ItemFetchResult> future) {
    }

    private final ItemFetchService fetchService;
    private final TrackedItemRepository trackedItemRepository;
    private final PriceSnapshotRepository priceSnapshotRepository;
    private final CollectionRunRepository collectionRunRepository;
    private final LatestPriceCache latestPriceCache;
    private final BackfillCaptureService backfillCaptureService;
    private final CollectionHeartbeat heartbeat;
    private final Clock clock;
    private final long perCallTimeoutSeconds;
    private final long overallTimeoutSeconds;

    public PriceCollector(ItemFetchService fetchService,
                          TrackedItemRepository trackedItemRepository,
                          PriceSnapshotRepository priceSnapshotRepository,
                          CollectionRunRepository collectionRunRepository,
                          LatestPriceCache latestPriceCache,
                          BackfillCaptureService backfillCaptureService,
                          CollectionHeartbeat heartbeat,
                          Clock clock,
                          @Value("${collection.per-call-timeout-seconds:5}") long perCallTimeoutSeconds,
                          @Value("${collection.overall-timeout-seconds:90}") long overallTimeoutSeconds) {
        this.fetchService = fetchService;
        this.trackedItemRepository = trackedItemRepository;
        this.priceSnapshotRepository = priceSnapshotRepository;
        this.collectionRunRepository = collectionRunRepository;
        this.latestPriceCache = latestPriceCache;
        this.backfillCaptureService = backfillCaptureService;
        this.heartbeat = heartbeat;
        this.clock = clock;
        this.perCallTimeoutSeconds = perCallTimeoutSeconds;
        this.overallTimeoutSeconds = overallTimeoutSeconds;
    }

    /**
     * The run's logical timestamp: run-start instant in UTC truncated to the minute (D-15). Every
     * snapshot in the tick shares it; a retried tick within the same minute collides idempotently.
     */
    public static OffsetDateTime normalizeCollectedAt(OffsetDateTime startedAt) {
        return startedAt.withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES);
    }

    @Scheduled(fixedDelayString = "${collection.fixed-delay-ms:600000}",
            initialDelayString = "${collection.initial-delay-ms:0}")
    public void collectTick() {
        OffsetDateTime startedAt = OffsetDateTime.now(clock);
        OffsetDateTime collectedAt = normalizeCollectedAt(startedAt);

        List<TrackedItem> items = trackedItemRepository.findByActiveTrue();
        CollectionRun run = collectionRunRepository.save(
                new CollectionRun(startedAt, null, items.size(), 0, 0, "RUNNING"));

        // Shared per-tick flag: the first 401/403 trips it so remaining items stop calling out (D-08).
        AtomicBoolean fatalAuth = new AtomicBoolean(false);

        // Fan out: one async fetch per SEARCH (category + name), each bounded by the per-call timeout (D-07).
        // 거래 조건별 품목(2부 주문서 등)은 같은 검색을 공유하므로 한 번만 호출하고 결과를 품목별로 나눈다 —
        // 일반 품목은 그룹 크기 1이라 기존과 같은 "품목당 한 호출"이다.
        Map<String, List<TrackedItem>> searches = items.stream().collect(Collectors.groupingBy(
                item -> item.getCategory() + '\u0000' + item.getDisplayName(), LinkedHashMap::new, Collectors.toList()));
        List<ItemFuture> futures = new ArrayList<>();
        for (List<TrackedItem> group : searches.values()) {
            TrackedItem first = group.get(0);
            List<ItemFetchService.FetchTarget> targets = group.stream()
                    .map(i -> new ItemFetchService.FetchTarget(i.getId(), i.getExternalItemId(), i.getTradeRemainCount()))
                    .toList();
            CompletableFuture<List<ItemFetchResult>> groupFuture = fetchService
                    .fetchGroup(targets, first.getCategory(), first.getDisplayName(), fatalAuth)
                    .orTimeout(perCallTimeoutSeconds, TimeUnit.SECONDS);
            for (TrackedItem item : group) {
                futures.add(new ItemFuture(item, groupFuture.thenApply(results -> results.stream()
                        .filter(r -> item.getId().equals(r.trackedItemId()))
                        .findFirst()
                        .orElse(null))));
            }
        }

        // Wait for all to settle, bounded by the overall timeout (< tick interval, D-07).
        awaitAll(futures);

        int succeeded = 0;
        int failed = 0;
        List<Long> noListingIds = new ArrayList<>();
        boolean anyRateLimited = false;
        for (ItemFuture itf : futures) {
            ItemFetchResult result = settledResult(itf.future());
            if (result != null && result.isSuccess()) {
                persistSnapshot(itf.item(), collectedAt, result);
                // Additive fail-open backfill hook (BACKFILL-01): ride this success to capture the
                // free YDayAvgPrice. Runs after the snapshot is committed and never throws, so it
                // cannot break the collection tick.
                backfillCaptureService.captureYDayAvg(itf.item(), result);
                succeeded++;
            } else if (result != null && result.isNoListing()) {
                // 거래 조건별 품목에 지금 매물이 없음 — 정상 답이라 실패로 세지 않는다(스냅샷 없음).
                noListingIds.add(itf.item().getId());
            } else {
                failed++;
                if (result != null && "RATE_LIMITED".equals(result.failureReason())) {
                    anyRateLimited = true;
                }
            }
        }

        if (!noListingIds.isEmpty()) {
            // 실패로 세지 않으므로 여기가 유일한 흔적: Id·이름·카테고리 설정이 틀린 품목도 "매물 없음"으로 보이기 때문에,
            // 같은 품목이 계속 찍히면 시드 설정을 의심한다.
            log.info("collection tick: {} trade-condition item(s) had no listing: {}", noListingIds.size(), noListingIds);
        }
        String status = succeeded + noListingIds.size() == items.size() ? "SUCCESS"
                : (succeeded == 0 ? "FAILED" : "PARTIAL_SUCCESS");
        // Categorical run marker (D-08/D-14): AUTH_ERROR wins over RATE_LIMITED; never a secret.
        String summaryMessage = fatalAuth.get() ? "AUTH_ERROR" : (anyRateLimited ? "RATE_LIMITED" : null);
        run.finish(OffsetDateTime.now(clock), succeeded, failed, status);
        run.setSummaryMessage(summaryMessage);
        collectionRunRepository.save(run);

        // Additive fail-open dead-man ping (MONITORING §4/§7): report the tick to the external switch
        // AFTER the run is persisted, so a ping problem can never affect the run record. Judged by the
        // succeeded count (not `status`): succeeded==0 pings /fail for an immediate alert; an empty
        // watchlist's false SUCCESS is thus reported as a failure. No-op when the ping URL is unset.
        heartbeat.report(succeeded);
    }

    private void awaitAll(List<ItemFuture> futures) {
        CompletableFuture<?>[] all = futures.stream().map(ItemFuture::future).toArray(CompletableFuture[]::new);
        try {
            CompletableFuture.allOf(all).get(overallTimeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            // Overall backstop tripped — unfinished items are counted failed below; never block the tick.
        } catch (ExecutionException e) {
            // Individual completions (incl. per-call timeouts) are inspected per-future below.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Returns the result only when the future completed normally; otherwise null (timed out/failed). */
    private ItemFetchResult settledResult(CompletableFuture<ItemFetchResult> future) {
        if (future.isDone() && !future.isCompletedExceptionally() && !future.isCancelled()) {
            try {
                return future.getNow(null);
            } catch (RuntimeException e) {
                return null;
            }
        }
        return null;
    }

    private void persistSnapshot(TrackedItem item, OffsetDateTime collectedAt, ItemFetchResult result) {
        // Idempotent: UNIQUE(tracked_item_id, collected_at) makes a retried tick a no-op (D-16).
        if (priceSnapshotRepository.existsByTrackedItem_IdAndCollectedAt(item.getId(), collectedAt)) {
            return;
        }
        try {
            priceSnapshotRepository.save(
                    new PriceSnapshot(item, collectedAt, result.minPrice(), result.recentPrice(),
                            result.fetchedAt()));
            // Evict-on-write (D-01): a new price landed, so drop the item's stale latest cache key so
            // the next GET /latest re-fills from the DB. Only on a real write — the idempotent
            // existsBy/duplicate skip paths leave the cache alone. evict is fail-open (Redis errors
            // swallowed) so a cache hiccup never breaks collection; the safety TTL backstops a miss.
            latestPriceCache.evict(item.getId());
        } catch (DataIntegrityViolationException duplicate) {
            // Lost a race on the UNIQUE constraint — treat as an idempotent skip, not a failure.
        }
    }
}
