package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.domain.CollectionItemResult;
import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.domain.ItemOutcome;
import com.lostark.tracker.collection.repository.CollectionItemResultRepository;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.lostark.ratelimit.ApiCallGate;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.price.service.LatestPriceCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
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
 * 예약 실행되는 수집 틱(COLL-01/02). {@code fixedDelay}(10분, 이전 틱과 절대 겹치지 않도록 fixedDelay 사용)마다,
 * 그리고 매일 0시 8분에 한 번 더({@link #afterMidnightTick()}) 다음을 수행한다. {@code collection_run}을
 * RUNNING으로 열고, 틱 전체가 공유하는 정규화된 {@code collected_at} 하나를 계산한다(D-15). {@link ItemFetchService}로 활성 품목 조회를 비동기로 fan-out하고,
 * {@code allOf().get(...)}으로 기다린다. 이때 호출별 타임아웃과 틱 간격보다 짧은 전체 타임아웃을 함께 건다(D-07,
 * 유일한 CRITICAL 실패 모드). 성공한 결과만 스냅샷으로 저장하고(멱등, UNIQUE, D-16), 느리거나 실패한 품목은 실행 건수에
 * 반영한다. 마지막으로 건수와 건수 기반 상태로 실행을 마무리하고(02-03에서 더 세분화), 품목마다 어떻게 끝났는지를
 * {@code collection_item_result}에 남긴다.
 */
@Component
@RunsOn(AppRole.WORKER)
public class PriceCollector {

    private static final Logger log = LoggerFactory.getLogger(PriceCollector.class);

    /**
     * 직전 수집이 성공으로 끝난 뒤 이 시간 안에는 다시 수집하지 않는다. API 한도가 분당 100회이고 한 번의 수집이 50회를
     * 넘게 호출하므로, 끝난 지 1분이 안 됐는데 또 수집하면 한도를 넘어 429가 난다.
     */
    static final Duration QUIET_PERIOD_AFTER_SUCCESS = Duration.ofMinutes(1);

    private record ItemFuture(TrackedItem item, CompletableFuture<ItemFetchResult> future) {
    }

    private final ItemFetchService fetchService;
    private final TrackedItemRepository trackedItemRepository;
    private final PriceSnapshotRepository priceSnapshotRepository;
    private final CollectionRunRepository collectionRunRepository;
    private final CollectionItemResultRepository itemResultRepository;
    private final LatestPriceCache latestPriceCache;
    private final BackfillCaptureService backfillCaptureService;
    private final CollectionHeartbeat heartbeat;
    private final ApiCallGate apiCallGate;
    private final Clock clock;
    private final long perCallTimeoutSeconds;
    private final long overallTimeoutSeconds;
    private final Duration fixedDelay;

    public PriceCollector(ItemFetchService fetchService,
                          TrackedItemRepository trackedItemRepository,
                          PriceSnapshotRepository priceSnapshotRepository,
                          CollectionRunRepository collectionRunRepository,
                          CollectionItemResultRepository itemResultRepository,
                          LatestPriceCache latestPriceCache,
                          BackfillCaptureService backfillCaptureService,
                          CollectionHeartbeat heartbeat,
                          ApiCallGate apiCallGate,
                          Clock clock,
                          @Value("${collection.per-call-timeout-seconds:5}") long perCallTimeoutSeconds,
                          @Value("${collection.overall-timeout-seconds:90}") long overallTimeoutSeconds,
                          @Value("${collection.fixed-delay-ms:600000}") long fixedDelayMs) {
        this.fetchService = fetchService;
        this.trackedItemRepository = trackedItemRepository;
        this.priceSnapshotRepository = priceSnapshotRepository;
        this.collectionRunRepository = collectionRunRepository;
        this.itemResultRepository = itemResultRepository;
        this.latestPriceCache = latestPriceCache;
        this.backfillCaptureService = backfillCaptureService;
        this.heartbeat = heartbeat;
        this.apiCallGate = apiCallGate;
        this.clock = clock;
        this.perCallTimeoutSeconds = perCallTimeoutSeconds;
        this.overallTimeoutSeconds = overallTimeoutSeconds;
        this.fixedDelay = Duration.ofMillis(fixedDelayMs);
    }

    /**
     * 실행의 논리적 시각: UTC 실행 시작 시각을 분 단위로 절삭한 값(D-15). 틱의 모든 스냅샷이 공유하며, 같은 분
     * 안에서 재시도된 틱은 멱등하게 충돌한다.
     */
    public static OffsetDateTime normalizeCollectedAt(OffsetDateTime startedAt) {
        return startedAt.withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES);
    }

    @Scheduled(fixedDelayString = "${collection.fixed-delay-ms:600000}",
            initialDelayString = "${collection.initial-delay-ms:0}")
    public void scheduledTick() {
        if (justCollected()) {
            log.info("collection tick skipped — the previous run succeeded less than {}s ago",
                    QUIET_PERIOD_AFTER_SUCCESS.toSeconds());
            return;
        }
        collectTick();
    }

    /**
     * 자정 직후에 비는 시세를 한 번 더 받는다. 로스트아크는 자정부터 몇 분 동안 정상 응답(200)에 빈 목록을 준다. 운영 기록
     * 두 달 치(2026-11~12)를 보면 0시 0~2분의 수집은 한 번도 시세를 받지 못했고, 3~6분은 비거나 일부만 온 날이 있었고,
     * 7분부터는 전부 왔다. 몇 분씩 이어지므로 {@code RetryPolicy}의 짧은 재시도로는 받을 수 없다.
     *
     * <p>7분이 아니라 8분인 이유는, 6분대에 일부만 받은 수집과 1분 넘게 떨어뜨려 API 한도(분당 100회)를 지키기
     * 위해서다. 예약 작업은 스레드 하나가 차례로 실행하므로 정규 틱과 동시에 돌지 않고, 방금 성공했으면 건너뛴다.
     *
     * <p>다음 수집 몫({@code reserveForNextCollection})은 10분 간격을 전제로 하므로 이 수집과 바로 다음 정규 틱에는
     * 맞지 않는다. 그 직전에 이용자 검색이 몰리면 일부 품목이 호출 제한으로 빠질 수 있고, 다음 틱이 다시 받는다.
     */
    @Scheduled(cron = "${collection.after-midnight-cron:0 8 0 * * *}", zone = "Asia/Seoul")
    public void afterMidnightTick() {
        scheduledTick();
    }

    /**
     * 방금 수집했는지 DB의 실행 기록으로 판단한다. 평소 틱은 10분 간격이라 걸리지 않고, 배포로 프로세스가 바뀐 직후의
     * 첫 틱(이전 프로세스가 막 수집을 끝낸 경우)과 {@link #afterMidnightTick()} 앞뒤의 틱만 걸린다.
     *
     * <p>일부라도 실패했거나, 중간에 끊겼거나, 품목이 없어 빈손으로 끝난 수집은 데이터가 비어 있으므로 바로 다시
     * 수집한다. 이때는 두 수집이 겹쳐 429가 날 수 있지만 다음 틱에서 회복된다.
     */
    private boolean justCollected() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        return collectionRunRepository.findTopByOrderByStartedAtDesc()
                .filter(run -> "SUCCESS".equals(run.getStatus()) && run.getItemsSucceeded() > 0
                        && run.getFinishedAt() != null)
                .map(CollectionRun::getFinishedAt)
                // 미래 시각이면(시계가 뒤로 조정된 경우) 무시한다. 안 그러면 그 시각이 될 때까지 수집이 멈춘다.
                .filter(finishedAt -> !finishedAt.isAfter(now))
                .filter(finishedAt -> finishedAt.isAfter(now.minus(QUIET_PERIOD_AFTER_SUCCESS)))
                .isPresent();
    }

    /** 수집 한 번. 방금 수집했는지는 따지지 않는다({@link #scheduledTick()}이 먼저 거른다). */
    public void collectTick() {
        OffsetDateTime startedAt = OffsetDateTime.now(clock);
        OffsetDateTime collectedAt = normalizeCollectedAt(startedAt);

        List<TrackedItem> items = trackedItemRepository.findByActiveTrue();
        CollectionRun run = collectionRunRepository.save(
                new CollectionRun(startedAt, null, items.size(), 0, 0, "RUNNING"));

        // 틱마다 공유하는 플래그: 첫 401/403이 이 플래그를 세우면 남은 품목은 외부 호출을 멈춘다(D-08).
        AtomicBoolean fatalAuth = new AtomicBoolean(false);

        // Fan-out: 검색(카테고리 + 이름)마다 비동기 조회 하나. 각각 호출별 타임아웃으로 제한한다(D-07).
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
                    .fetchGroup(targets, first.getCategory(), first.getDisplayName(), run.getId(), fatalAuth)
                    .orTimeout(perCallTimeoutSeconds, TimeUnit.SECONDS);
            for (TrackedItem item : group) {
                futures.add(new ItemFuture(item, groupFuture.thenApply(results -> results.stream()
                        .filter(r -> item.getId().equals(r.trackedItemId()))
                        .findFirst()
                        .orElseThrow())));
            }
        }

        // 모두 끝나기를 기다리되 전체 타임아웃(< 틱 간격, D-07)으로 제한한다.
        awaitAll(futures);

        // 이번 호출이 끝났으니 검색·백필이 토큰을 마음껏 쓰게 하고, 다음 수집이 가까워지면 이만큼 남기게 한다(D5).
        apiCallGate.reserveForNextCollection(searches.size(), fixedDelay);

        int succeeded = 0;
        int failed = 0;
        List<Long> noListingIds = new ArrayList<>();
        List<CollectionItemResult> itemResults = new ArrayList<>();
        boolean anyRateLimited = false;
        boolean anyTransient = false;
        for (ItemFuture itf : futures) {
            ItemFetchResult result = settledResult(itf);
            itemResults.add(new CollectionItemResult(run.getId(), itf.item().getId(), result.outcome(), result.minPrice()));
            if (result.isSuccess()) {
                persistSnapshot(itf.item(), collectedAt, result);
                // 덧붙인 fail-open 백필 훅(BACKFILL-01): 이번 성공에 얹혀 추가 비용 없이 YDayAvgPrice를 저장한다.
                // 스냅샷이 커밋된 뒤 실행되고 예외를 던지지 않으므로 수집 틱을 깨뜨릴 수 없다.
                backfillCaptureService.captureYDayAvg(itf.item(), result);
                succeeded++;
            } else if (result.isNoListing()) {
                // 거래 조건별 품목에 지금 매물이 없음 — 정상 답이라 실패로 세지 않는다(스냅샷 없음).
                noListingIds.add(itf.item().getId());
            } else {
                failed++;
                anyRateLimited |= result.outcome() == ItemOutcome.RATE_LIMITED;
                anyTransient |= result.outcome() == ItemOutcome.TRANSIENT;
            }
        }

        if (!noListingIds.isEmpty()) {
            // 실패로 세지 않으므로 따로 알린다: Id·이름·카테고리 설정이 틀린 품목도 "매물 없음"으로 보이기 때문에, 같은
            // 품목이 계속 찍히면 시드 설정을 의심한다.
            log.info("collection tick: {} trade-condition item(s) had no listing: {}", noListingIds.size(), noListingIds);
        }
        String status = succeeded + noListingIds.size() == items.size() ? "SUCCESS"
                : (succeeded == 0 ? "FAILED" : "PARTIAL_SUCCESS");
        // 실행 분류 마커(D-08/D-14): AUTH_ERROR가 RATE_LIMITED보다 우선한다. 비밀값은 절대 담지 않는다.
        // 5xx가 이어지면 앞 품목의 재시도가 토큰을 다 써서 뒤 품목이 RATE_LIMITED로 끝난다. 원인은 서버 오류이므로
        // 섞여 있으면 호출 제한으로 표시하지 않는다.
        String summaryMessage = fatalAuth.get() ? "AUTH_ERROR"
                : (anyRateLimited && !anyTransient ? "RATE_LIMITED" : null);
        run.finish(OffsetDateTime.now(clock), succeeded, failed, status);
        run.setSummaryMessage(summaryMessage);
        collectionRunRepository.save(run);

        // 덧붙인 fail-open dead-man ping(MONITORING §4/§7): 실행이 저장된 뒤에 틱을 외부 스위치에 알리므로, ping
        // 문제가 실행 기록에 영향을 줄 수 없다. `status`가 아니라 succeeded 건수로 판단한다. succeeded==0이면
        // /fail로 ping을 보내 즉시 알리고, 워치리스트가 비어 생기는 거짓 SUCCESS도 이렇게 실패로 보고된다. ping
        // URL이 없으면 아무 일도 하지 않는다.
        heartbeat.report(succeeded);

        saveItemResults(run, itemResults);
    }

    /** 품목별 결과는 진단용 기록이므로 저장에 실패해도 수집은 성공이다(fail-open). */
    private void saveItemResults(CollectionRun run, List<CollectionItemResult> itemResults) {
        try {
            itemResultRepository.saveAll(itemResults);
        } catch (RuntimeException e) {
            log.warn("item results not saved for collection run {}", run.getId(), e);
        }
    }

    private void awaitAll(List<ItemFuture> futures) {
        CompletableFuture<?>[] all = futures.stream().map(ItemFuture::future).toArray(CompletableFuture[]::new);
        try {
            CompletableFuture.allOf(all).get(overallTimeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            // 전체 타임아웃 도달. 끝나지 않은 품목은 아래에서 실패로 센다. 틱을 절대 막지 않는다.
        } catch (ExecutionException e) {
            // 개별 완료 여부(호출별 타임아웃 포함)는 아래에서 future마다 확인한다.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** 끝난 조회는 그 결과를, 끝나지 못한 조회는 이유(제한 시간 초과 / 그 밖의 예외)를 돌려준다. */
    private static ItemFetchResult settledResult(ItemFuture itf) {
        Long itemId = itf.item().getId();
        return switch (itf.future().state()) {
            case SUCCESS -> itf.future().resultNow();
            case FAILED -> ItemFetchResult.withoutPrice(itemId,
                    itf.future().exceptionNow() instanceof TimeoutException ? ItemOutcome.TIMEOUT : ItemOutcome.ERROR);
            case RUNNING, CANCELLED -> ItemFetchResult.withoutPrice(itemId, ItemOutcome.TIMEOUT);
        };
    }

    private void persistSnapshot(TrackedItem item, OffsetDateTime collectedAt, ItemFetchResult result) {
        // 멱등: UNIQUE(tracked_item_id, collected_at) 덕분에 재시도된 틱은 아무 일도 하지 않는다(D-16).
        if (priceSnapshotRepository.existsByTrackedItem_IdAndCollectedAt(item.getId(), collectedAt)) {
            return;
        }
        try {
            priceSnapshotRepository.save(
                    new PriceSnapshot(item, collectedAt, result.minPrice(), result.recentPrice(),
                            result.fetchedAt()));
            // 쓰기 시 제거(D-01): 새 가격이 들어왔으니 이 품목의 오래된 최신가 캐시 키를 지워 다음 GET /latest가
            // DB에서 다시 채우게 한다. 실제로 쓴 경우에만 수행하고, 멱등 existsBy/중복 건너뛰기 경로에서는 캐시를
            // 건드리지 않는다. evict는 fail-open(Redis 오류를 삼킴)이라 캐시 문제가 수집을 깨뜨리지 않으며, 제거에
            // 실패해도 안전 TTL이 받쳐 준다.
            latestPriceCache.evict(item.getId());
        } catch (DataIntegrityViolationException duplicate) {
            // UNIQUE 제약에서 경합에 졌다. 실패가 아니라 멱등 건너뛰기로 처리한다.
        }
    }
}
