package com.lostark.tracker.collection.service;

import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.dto.ItemDetailResponse;
import com.lostark.tracker.lostark.dto.MarketStat;
import com.lostark.tracker.lostark.error.AuthApiException;
import com.lostark.tracker.lostark.ratelimit.RedisTokenBucket;
import com.lostark.tracker.price.domain.DailyStatSource;
import com.lostark.tracker.price.repository.ItemDailyStatRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Backfills every active item's past daily-average gaps from the detail API {@code Stats[]} (Phase
 * 17.4, D-01 source ②, BACKFILL-02). Runs on startup ({@link ApplicationRunner}) AND once a day
 * ({@link Scheduled} cron) so a restart re-fills the last ~14 days and long-running servers refresh
 * daily — both idempotent (D-03). Covers materials AND engraving books: {@code getItemDetail} selects
 * each item's real-trade detail element (an engraving's bound trade-once variant has all-zero Stats;
 * the freely traded variant carries the real series), and the {@code AvgPrice > 0} guard below drops
 * any residual empty day. YDayAvgPrice (17.4-02) still supplies the going-forward series in parallel.
 *
 * <p>Respects the shared {@link RedisTokenBucket} budget: when the bucket is momentarily empty it waits for a
 * refill (bounded — {@link #MAX_TOKEN_WAIT_SECONDS} per call) before skipping, because at startup it competes
 * with the first collection tick (2부: 57 search calls + 57 detail calls &gt; the 90-token bucket), and a plain
 * skip would silently drop items' backfill until the next daily run. It is
 * per-item fail-open, with a fatal-auth short-circuit. Only the item id is logged (never the key).
 * Excluded from the {@code test} profile (like {@code WatchlistSeeder}) so it never auto-fires real API
 * calls during integration tests; {@code DetailStatsBackfillRunnerIT} drives {@link #backfill()} directly.
 */
@Component
@Profile("!test")
public class DetailStatsBackfillRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DetailStatsBackfillRunner.class);

    private final LostarkApiClient apiClient;
    private final TrackedItemRepository trackedItemRepo;
    private final ItemDailyStatRepository dailyStatRepo;
    private final RedisTokenBucket rateLimiter;

    /**
     * 토큰 한 개를 기다리는 최대 시간. 버킷은 분당 90개 리필(초당 1.5개)이라 보통 1초 안에 풀린다 — 상한은 버킷이 다른
     * 소비자에게 계속 비워지는 비정상 상황에서 백필이 스케줄러 스레드(기본 1개, 수집 틱과 공유)를 붙잡지 않게 하려는 것.
     */
    static final int MAX_TOKEN_WAIT_SECONDS = 30;

    /**
     * 기동 백필을 미루는 시간. 첫 수집 틱(prod initial-delay 10s)이 검색 57회로 버킷을 쓰고 끝난 뒤, 버킷이 다시 차고
     * 나서 상세 57회를 돌리려는 것 — 동시에 돌면 114회 &gt; 90 토큰이라 백필은 기다리는 동안 수집 틱이 RATE_LIMITED로
     * 품목을 놓친다(배포 직후마다 PARTIAL_SUCCESS).
     */
    private final long startupDelayMs;

    @Autowired
    public DetailStatsBackfillRunner(LostarkApiClient apiClient,
                                     TrackedItemRepository trackedItemRepo,
                                     ItemDailyStatRepository dailyStatRepo,
                                     RedisTokenBucket rateLimiter,
                                     @Value("${backfill.startup-delay-ms:60000}") long startupDelayMs) {
        this.apiClient = apiClient;
        this.trackedItemRepo = trackedItemRepo;
        this.dailyStatRepo = dailyStatRepo;
        this.rateLimiter = rateLimiter;
        this.startupDelayMs = startupDelayMs;
    }

    /** 테스트용: {@link #backfill()}을 직접 호출하므로 기동 지연은 쓰지 않는다. */
    DetailStatsBackfillRunner(LostarkApiClient apiClient, TrackedItemRepository trackedItemRepo,
                              ItemDailyStatRepository dailyStatRepo, RedisTokenBucket rateLimiter) {
        this(apiClient, trackedItemRepo, dailyStatRepo, rateLimiter, 0);
    }

    /** Startup trigger (D-03): re-fill the last ~14 days on every boot. */
    @Override
    public void run(ApplicationArguments args) {
        // 별도 스레드에서 지연 후 실행: 기동(ApplicationReady)을 막지 않고, 첫 수집 틱과 토큰을 다투지 않는다.
        Thread.ofVirtual().name("detail-backfill-startup").start(() -> {
            try {
                Thread.sleep(startupDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            backfill();
        });
    }

    /** Once-a-day trigger (D-03): @EnableScheduling is app-wide (CollectionConfig). */
    @Scheduled(cron = "${backfill.detail-cron:0 30 4 * * *}")
    public void scheduledBackfill() {
        backfill();
    }

    void backfill() {
        // Id당 상세 호출 한 번: 2부 주문서는 같은 Id에 거래 조건별 품목이 3개라, 상세 배열을 한 번 받아 원소를
        // 품목마다 고른다(part2-domain.md §6.3). 일반 품목은 그룹 크기 1이라 기존과 같다.
        Map<String, List<TrackedItem>> byExternalId = trackedItemRepo.findByActiveTrue().stream()
                .collect(Collectors.groupingBy(TrackedItem::getExternalItemId, LinkedHashMap::new, Collectors.toList()));
        for (List<TrackedItem> group : byExternalId.values()) {
            TrackedItem first = group.get(0);
            if (!acquireToken()) {
                log.info("detail backfill skipped item {} — rate-limit budget exhausted", first.getId());
                continue;
            }
            try {
                long externalId = Long.parseLong(first.getExternalItemId());
                boolean byTradeCondition = group.stream().anyMatch(i -> i.getTradeRemainCount() != null);
                // 거래 조건 구분이 없는 Id는 기존 경로 그대로(getItemDetail이 실거래가 가장 많은 원소를 고름).
                List<ItemDetailResponse> details = byTradeCondition
                        ? apiClient.getItemDetails(externalId)
                        : List.of(apiClient.getItemDetail(externalId));
                for (TrackedItem item : group) {
                    upsertStats(item, byTradeCondition ? select(details, item.getTradeRemainCount()) : details.get(0));
                }
            } catch (AuthApiException e) {
                // Fatal auth: stop the whole run (no key in the message).
                log.warn("detail backfill stopped — fatal auth");
                break;
            } catch (RuntimeException e) {
                // Per-item fail-open: one bad item never aborts the run; next trigger retries.
                log.warn("detail backfill failed for item {}", first.getId(), e);
            }
        }
    }

    private boolean acquireToken() {
        for (int waited = 0; ; waited++) {
            if (rateLimiter.tryAcquire()) {
                return true;
            }
            if (waited >= MAX_TOKEN_WAIT_SECONDS) {
                return false;
            }
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    /** 거래 조건이 같은 원소. 품목에 거래 조건이 없으면(같은 Id의 혼재 그룹) 실거래가 가장 많은 원소. */
    private static ItemDetailResponse select(List<ItemDetailResponse> details, Integer tradeRemainCount) {
        if (tradeRemainCount == null) {
            return LostarkApiClient.selectTradedDetail(details);
        }
        return details.stream()
                .filter(d -> tradeRemainCount.equals(d.tradeRemainCount()))
                .findFirst()
                .orElse(new ItemDetailResponse(List.of()));
    }

    private void upsertStats(TrackedItem item, ItemDetailResponse detail) {
        for (MarketStat stat : detail.stats()) {
            // Defensive skip: any unfilled day (AvgPrice 0) — no trades that day for this element.
            if (stat.avgPrice() == null || stat.avgPrice() <= 0) {
                continue;
            }
            LocalDate day = LocalDate.parse(stat.date().substring(0, 10));
            dailyStatRepo.upsertDailyStat(item.getId(), day,
                    BigDecimal.valueOf(stat.avgPrice()), stat.tradeCount(), DailyStatSource.DETAIL_STATS.name());
        }
    }
}
