package com.lostark.tracker.collection.service;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.dto.ItemDetailResponse;
import com.lostark.tracker.lostark.dto.MarketStat;
import com.lostark.tracker.lostark.error.AuthApiException;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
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
 * 상세 API의 {@code Stats[]}로 모든 활성 품목의 과거 일별 평균가 공백을 채운다(Phase 17.4, D-01 소스 ②,
 * BACKFILL-02). 기동 시({@link ApplicationRunner})와 하루 한 번({@link Scheduled} cron) 실행하므로, 재시작하면 최근
 * 약 14일을 다시 채우고 오래 떠 있는 서버는 매일 갱신된다. 둘 다 멱등이다(D-03). 재료와 각인서를 모두 다룬다.
 * {@code getItemDetail}이 품목마다 실제로 거래된 상세 원소를 고르고(각인서의 귀속·1회 거래 원소는 Stats가 모두
 * 0이고, 자유 거래 원소에 실제 시계열이 있다), 아래의 {@code AvgPrice > 0} 가드가 남은 빈 날을 걸러 낸다.
 * YDayAvgPrice(17.4-02)는 앞으로의 시계열을 계속 함께 공급한다.
 *
 * <p>호출마다 {@code ApiCallGate}가 토큰이 날 때까지 잠시 기다려 준다. 그동안 수집이 밀리지 않도록 수집 틱이 쓰는
 * 스케줄러 스레드가 아니라 별도 스레드에서 돈다. 기다려도 못 얻거나 429를 받으면 남은 품목도 마찬가지이므로 전체를
 * 멈춘다. 못 채운 날은 다음 실행이 최근 약 14일을 통째로 다시 채우며 메운다. 그 밖의 오류는 품목별로 fail-open이고,
 * 치명적 인증 오류에서는 전체를 즉시 중단한다. 품목 id만 기록하고 키는 절대 기록하지 않는다.
 *
 * <p>({@code CatalogReconciler}처럼) {@code test} 프로필에서 제외해 통합 테스트 중 실제 API 호출이 자동으로 나가지 않게
 * 한다. {@code DetailStatsBackfillRunnerIT}는 {@link #backfill()}을 직접 호출한다.
 */
@Component
@RunsOn(AppRole.WORKER)
@Profile("!test")
public class DetailStatsBackfillRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DetailStatsBackfillRunner.class);

    private final LostarkApiClient apiClient;
    private final TrackedItemRepository trackedItemRepo;
    private final ItemDailyStatRepository dailyStatRepo;

    /**
     * 기동 백필을 미루는 시간. 첫 수집 틱(prod initial-delay 10s)이 검색 57회로 버킷을 쓰고 끝난 뒤, 버킷이 다시 차고
     * 나서 상세 57회를 돌리려는 것이다. 첫 틱의 몫은 게이트가 보장하지 못하므로(이전 worker가 적은 시각을 쓴다) 동시에
     * 돌면 114회 &gt; 90 토큰이라 수집 틱이 RATE_LIMITED로 품목을 놓친다(배포 직후마다 PARTIAL_SUCCESS).
     */
    private final long startupDelayMs;

    @Autowired
    public DetailStatsBackfillRunner(LostarkApiClient apiClient,
                                     TrackedItemRepository trackedItemRepo,
                                     ItemDailyStatRepository dailyStatRepo,
                                     @Value("${backfill.startup-delay-ms:60000}") long startupDelayMs) {
        this.apiClient = apiClient;
        this.trackedItemRepo = trackedItemRepo;
        this.dailyStatRepo = dailyStatRepo;
        this.startupDelayMs = startupDelayMs;
    }

    /** 테스트용: {@link #backfill()}을 직접 호출하므로 기동 지연은 쓰지 않는다. */
    DetailStatsBackfillRunner(LostarkApiClient apiClient, TrackedItemRepository trackedItemRepo,
                              ItemDailyStatRepository dailyStatRepo) {
        this(apiClient, trackedItemRepo, dailyStatRepo, 0);
    }

    /** 기동 트리거(D-03): 부팅할 때마다 최근 약 14일을 다시 채운다. */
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
            backfillOrLog();
        });
    }

    /** 하루 한 번 트리거(D-03). 스케줄링은 CollectionConfig의 @EnableScheduling이 켠다. */
    @Scheduled(cron = "${backfill.detail-cron:0 30 4 * * *}")
    public void scheduledBackfill() {
        // 스케줄러 스레드는 하나이고 수집 틱도 거기서 돈다. 여기서 토큰을 기다리면 수집이 늦어진다.
        Thread.ofVirtual().name("detail-backfill-daily").start(this::backfillOrLog);
    }

    /** 별도 스레드에서는 스케줄러가 대신 기록해 주지 않으므로, 품목 조회처럼 시작부터 실패한 경우를 여기서 남긴다. */
    private void backfillOrLog() {
        try {
            backfill();
        } catch (RuntimeException e) {
            log.error("detail backfill failed", e);
        }
    }

    void backfill() {
        // Id당 상세 호출 한 번: 2부 주문서는 같은 Id에 거래 조건별 품목이 3개라, 상세 배열을 한 번 받아 원소를
        // 품목마다 고른다(part2-domain.md §6.3). 일반 품목은 그룹 크기 1이라 기존과 같다.
        Map<String, List<TrackedItem>> byExternalId = trackedItemRepo.findByActiveTrue().stream()
                .collect(Collectors.groupingBy(TrackedItem::getExternalItemId, LinkedHashMap::new, Collectors.toList()));
        for (List<TrackedItem> group : byExternalId.values()) {
            TrackedItem first = group.get(0);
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
                // 치명적 인증 오류: 실행 전체를 중단한다(메시지에 키 없음).
                log.warn("detail backfill stopped — fatal auth");
                break;
            } catch (RateLimitedApiException e) {
                log.warn("detail backfill stopped at item {} — rate limited, the next run refills the rest", first.getId());
                break;
            } catch (RuntimeException e) {
                // 품목별 fail-open: 한 품목의 문제로 실행을 중단하지 않는다. 다음 트리거에서 다시 시도한다.
                log.warn("detail backfill failed for item {}", first.getId(), e);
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
            // 방어적 건너뛰기: 값이 없는 날(AvgPrice 0)은 이 원소의 거래가 없던 날이다.
            if (stat.avgPrice() == null || stat.avgPrice() <= 0) {
                continue;
            }
            LocalDate day = LocalDate.parse(stat.date().substring(0, 10));
            dailyStatRepo.upsertDailyStat(item.getId(), day,
                    BigDecimal.valueOf(stat.avgPrice()), stat.tradeCount(), DailyStatSource.DETAIL_STATS.name());
        }
    }
}
