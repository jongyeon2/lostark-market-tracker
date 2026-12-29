package com.lostark.tracker.collection.service;

import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.dto.ItemDetailResponse;
import com.lostark.tracker.lostark.dto.MarketStat;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.price.domain.DailyStatSource;
import com.lostark.tracker.price.domain.ItemDailyStat;
import com.lostark.tracker.price.repository.ItemDailyStatRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 상세 Stats 백필(Phase 17.4, plan 03. 범위는 quick 260707-tzj에서 바로잡음)을 Testcontainers에서 고정한다.
 * AvgPrice&gt;0인 날만 DETAIL_STATS로 upsert하고, 다시 실행해도 멱등이며, 이제 각인서도 백필한다(실제로 거래된 상세
 * 원소에 시계열이 있다). 러너는 {@code @Profile("!test")}이므로 여기서는 mock API와 레이트리미터로 직접 생성하며,
 * 실제 API는 호출하지 않는다.
 */
@SpringBootTest
@ActiveProfiles("test")
class DetailStatsBackfillRunnerIT extends PostgresRedisContainers {

    @Autowired
    ItemDailyStatRepository itemDailyStatRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;

    private static final LocalDate BASE = LocalDate.of(2026, 7, 7);

    private LostarkApiClient apiClient;
    private DetailStatsBackfillRunner runner;

    private TrackedItem material;
    private TrackedItem engraving;

    @BeforeEach
    void setUp() {
        itemDailyStatRepository.deleteAll();
        // 숫자로 된 외부 id(러너가 Long.parseLong으로 파싱한다). 품목 식별 유니크 제약(V11)을 피하려고
        // 실행마다 고유하게 만든다.
        material = trackedItemRepository.save(new TrackedItem(
                "9" + System.nanoTime(), "운명의 파괴석 결정", "50010", null, "재련재료", "MATERIAL"));
        engraving = trackedItemRepository.save(new TrackedItem(
                "8" + System.nanoTime(), "유물 원한 각인서", "40000", null, "각인서", "DEALER"));

        apiClient = mock(LostarkApiClient.class);
        runner = new DetailStatsBackfillRunner(apiClient, trackedItemRepository, itemDailyStatRepository);

        // 기본값: 공유 Testcontainers DB에 남아 있는 다른 활성 품목은 빈 Stats를 반환한다(행 없음, NPE 없음).
        // 아래에서 특정 품목만 재정의한다(Mockito: 마지막으로 일치한 stub이 이긴다).
        when(apiClient.getItemDetail(anyLong())).thenReturn(new ItemDetailResponse(List.of()));

        // 재료: 일별 통계 14개, 그중 하나는 AvgPrice=0(값이 없는 날 -> 가드가 건너뜀).
        List<MarketStat> materialStats = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            double avg = (i == 0) ? 0.0 : 1000.0 + i;
            materialStats.add(new MarketStat(BASE.minusDays(i).toString(), avg, 10L));
        }
        when(apiClient.getItemDetail(Long.parseLong(material.getExternalItemId())))
                .thenReturn(new ItemDetailResponse(materialStats));

        // 각인서: getItemDetail이 이미 실제 거래 원소 하나로 좁혔으므로 여기서는 14일이 모두 양수다. 이제 러너가
        // 이를 백필해야 한다(예전에는 각인서를 제외했다).
        List<MarketStat> engravingStats = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            engravingStats.add(new MarketStat(BASE.minusDays(i).toString(), 145000.0 + i, 900L));
        }
        when(apiClient.getItemDetail(Long.parseLong(engraving.getExternalItemId())))
                .thenReturn(new ItemDetailResponse(engravingStats));
    }

    @AfterEach
    void tidy() {
        itemDailyStatRepository.deleteAll();
        trackedItemRepository.deleteById(material.getId());
        trackedItemRepository.deleteById(engraving.getId());
    }

    @Test
    void backfillsOnlyPositiveAvgDaysAsDetailStats() {
        runner.backfill();

        List<ItemDailyStat> rows = itemDailyStatRepository
                .findByTrackedItemIdAndStatDateBetweenOrderByStatDateAsc(material.getId(), BASE.minusDays(13), BASE);
        assertThat(rows).hasSize(13); // 14일에서 AvgPrice=0인 하루를 뺀 값
        assertThat(rows).allMatch(r -> r.getSource() == DailyStatSource.DETAIL_STATS);
        assertThat(rows).allMatch(r -> r.getTradeCount() == 10L); // Stats[]의 TradeCount가 그대로 저장된다(V12)
        assertThat(rows).noneMatch(r -> r.getStatDate().equals(BASE)); // AvgPrice=0인 날(i==0)은 건너뜀
    }

    @Test
    void reRunIsIdempotent() {
        runner.backfill();
        runner.backfill();

        List<ItemDailyStat> rows = itemDailyStatRepository
                .findByTrackedItemIdAndStatDateBetweenOrderByStatDateAsc(material.getId(), BASE.minusDays(13), BASE);
        assertThat(rows).hasSize(13);
    }

    @Test
    void tradeConditionItemsSharingAnIdGetTheirOwnElementFromOneDetailCall() {
        // 2부 주문서: 같은 Id에 거래 조건 0/1/2 품목. 상세 배열은 원소마다 TradeRemainCount가 다르고, 실측상
        // Stats가 전부 0인 원소(3)도 섞여 온다(part2-domain.md §6.3).
        String id = "7" + System.nanoTime();
        List<TrackedItem> scrolls = new ArrayList<>();
        for (int trade = 0; trade <= 2; trade++) {
            scrolls.add(trackedItemRepository.save(new TrackedItem(
                    id, "5등급 귀걸이 마력 주입 주문서", "250020", null, "주문서", "MATERIAL", trade)));
        }
        List<ItemDetailResponse> details = new ArrayList<>();
        for (int trade = 3; trade >= 0; trade--) {
            double avg = trade == 3 ? 0.0 : 170000.0 + trade * 1000;
            details.add(new ItemDetailResponse(List.of(new MarketStat(BASE.toString(), avg, trade == 3 ? 0L : 100L)), trade));
        }
        when(apiClient.getItemDetails(Long.parseLong(id))).thenReturn(details);
        try {
            runner.backfill();

            // 거래 조건 품목 셋이 상세 호출 한 번을 나눠 쓴다(레이트리밋 예산).
            verify(apiClient).getItemDetails(Long.parseLong(id));
            for (TrackedItem scroll : scrolls) {
                List<ItemDailyStat> rows = itemDailyStatRepository
                        .findByTrackedItemIdAndStatDateBetweenOrderByStatDateAsc(scroll.getId(), BASE, BASE);
                assertThat(rows).hasSize(1);
                assertThat(rows.get(0).getAvgPrice().doubleValue())
                        .isEqualTo(170000.0 + scroll.getTradeRemainCount() * 1000);
            }
        } finally {
            itemDailyStatRepository.deleteAll();
            scrolls.forEach(t -> trackedItemRepository.deleteById(t.getId()));
        }
    }

    @Test
    void engravingItemsAreAlsoBackfilled() {
        runner.backfill();

        // 각인서도 조회한다(이제 모든 활성 품목이 대상이다, quick 260707-tzj). 실제 거래 시계열(14일 모두 양수)이
        // DETAIL_STATS로 upsert된다.
        verify(apiClient).getItemDetail(Long.parseLong(engraving.getExternalItemId()));
        List<ItemDailyStat> rows = itemDailyStatRepository
                .findByTrackedItemIdAndStatDateBetweenOrderByStatDateAsc(engraving.getId(), BASE.minusDays(13), BASE);
        assertThat(rows).hasSize(14);
        assertThat(rows).allMatch(r -> r.getSource() == DailyStatSource.DETAIL_STATS);
    }

    /** 스케줄러 스레드는 하나라, 백필이 거기서 토큰을 기다리면 수집 틱이 밀린다. */
    @Test
    void dailyBackfillDoesNotOccupyTheSchedulerThread() throws Exception {
        CompletableFuture<Thread> calledOn = new CompletableFuture<>();
        when(apiClient.getItemDetail(anyLong())).thenAnswer(invocation -> {
            calledOn.complete(Thread.currentThread());
            throw new RateLimitedApiException("429"); // 한 번만 부르고 끝난다
        });

        runner.scheduledBackfill();

        assertThat(calledOn.get(10, TimeUnit.SECONDS)).isNotSameAs(Thread.currentThread());
    }

    /** 첫 거절이 이미 최대로 기다린 결과이므로 남은 품목마다 다시 기다리지 않는다. */
    @Test
    void stopsAtTheFirstRateLimitInsteadOfWaitingForEveryItem() {
        when(apiClient.getItemDetail(anyLong())).thenThrow(new RateLimitedApiException("429"));

        runner.backfill();

        verify(apiClient, times(1)).getItemDetail(anyLong());
    }
}
