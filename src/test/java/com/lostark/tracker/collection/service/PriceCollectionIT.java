package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.repository.CollectionItemResultRepository;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.dto.MarketItem;
import com.lostark.tracker.lostark.dto.MarketItemsResponse;
import com.lostark.tracker.lostark.ratelimit.ApiCallGate;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.ItemDailyStatRepository;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.price.service.LatestPriceCache;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 예약 틱을 Testcontainers에서 처음부터 끝까지 증명한다(COLL-01/02, Success Criteria 1/4/5): 틱으로 정규화해
 * 공유하는 collected_at, 멱등 재실행(UNIQUE), 멈춘 품목의 타임아웃 격리, 건수가 기록된 collection_run.
 * collected_at이 결정적이도록 시계를 고정하고, LostarkApiClient를 mock으로 바꿔 실제 HTTP는 일어나지 않는다.
 */
@SpringBootTest
class PriceCollectionIT extends PostgresRedisContainers {

    @MockitoBean
    LostarkApiClient apiClient;

    @Autowired
    ItemFetchService itemFetchService;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    CollectionRunRepository collectionRunRepository;
    @Autowired
    CollectionItemResultRepository itemResultRepository;
    @Autowired
    LatestPriceCache latestPriceCache;
    @Autowired
    BackfillCaptureService backfillCaptureService;
    @Autowired
    ItemDailyStatRepository itemDailyStatRepository;
    // (@MockitoBean이 아닌) 지역 mock으로 틱의 dead-man ping을 잡아 검증한다(MONITORING §9). 의도적으로 컨텍스트
    // 빈을 쓰지 않는다. 이 IT에는 `test` 프로필이 없어 실제 @Scheduled 수집기가 기동 틱을 실행하는데(initial-delay
    // 기본값 0), @MockitoBean을 쓰면 그 엉뚱한 틱이 호출 횟수를 오염시킨다. 아래에서 직접 만든 collector()만 이
    // mock을 쓰므로 verify()가 정확하다.
    private final CollectionHeartbeat heartbeat = mock(CollectionHeartbeat.class);
    private final ApiCallGate apiCallGate = mock(ApiCallGate.class);

    // 시계 고정 -> 이 테스트의 모든 틱에서 collected_at == 2026-06-22T09:15:00Z.
    private static final Instant FIXED = Instant.parse("2026-06-22T09:15:30Z");
    private static final OffsetDateTime EXPECTED_COLLECTED_AT = OffsetDateTime.parse("2026-06-22T09:15:00Z");

    private PriceCollector collector(long perCallSeconds, long overallSeconds) {
        return new PriceCollector(itemFetchService, trackedItemRepository, priceSnapshotRepository,
                collectionRunRepository, itemResultRepository, latestPriceCache, backfillCaptureService, heartbeat,
                apiCallGate, Clock.fixed(FIXED, ZoneOffset.UTC), perCallSeconds, overallSeconds, 600_000);
    }

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        collectionRunRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    // 거래 조건 테스트는 YDayAvgPrice를 실어 보내므로 백필 캡처가 item_daily_stats 행을 만든다 — 남기면 다른 IT의
    // tracked_item deleteAll이 FK에 걸린다(공유 Testcontainers DB).
    @AfterEach
    void tidyDailyStats() {
        itemDailyStatRepository.deleteAll();
    }

    private TrackedItem seed(String externalId, String name) {
        return trackedItemRepository.save(new TrackedItem(externalId, name, "50010"));
    }

    private static MarketItemsResponse oneItem(long id, long price) {
        return new MarketItemsResponse(1, 10, 1, List.of(new MarketItem(id, "item" + id, price, null)));
    }

    @Test
    void tickWritesOneSnapshotPerItemAllSharingCollectedAtAndRecordsRun() {
        seed("1001", "itemA");
        seed("1002", "itemB");
        seed("1003", "itemC");
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA"), any())).thenReturn(oneItem(1001, 100));
        when(apiClient.searchMarketItems(eq("50010"), eq("itemB"), any())).thenReturn(oneItem(1002, 200));
        when(apiClient.searchMarketItems(eq("50010"), eq("itemC"), any())).thenReturn(oneItem(1003, 300));

        collector(2, 3).collectTick();

        List<PriceSnapshot> snaps = priceSnapshotRepository.findAll();
        assertThat(snaps).hasSize(3);
        assertThat(snaps).allSatisfy(s ->
                assertThat(s.getCollectedAt().toInstant()).isEqualTo(EXPECTED_COLLECTED_AT.toInstant()));
        assertThat(snaps).allSatisfy(s -> assertThat(s.getFetchedAt()).isNotNull());

        CollectionRun run = latestRun();
        assertThat(run.getStartedAt()).isNotNull();
        assertThat(run.getFinishedAt()).isNotNull();
        assertThat(run.getItemsAttempted()).isEqualTo(3);
        assertThat(run.getItemsSucceeded()).isEqualTo(3);
        assertThat(run.getItemsFailed()).isEqualTo(0);
        assertThat(run.getStatus()).isEqualTo("SUCCESS");
    }

    @Test
    void reRunningSameTickWritesNoDuplicateSnapshot() {
        seed("1001", "itemA");
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA"), any())).thenReturn(oneItem(1001, 100));

        collector(2, 3).collectTick();
        collector(2, 3).collectTick(); // 같은 고정 시계 -> 같은 collected_at -> UNIQUE가 중복을 막는다

        assertThat(priceSnapshotRepository.findAll()).hasSize(1);
    }

    @Test
    void hangingItemDoesNotBlockOthersAndIsCountedFailed() {
        seed("1001", "itemA");
        seed("1002", "itemB"); // 이 품목은 멈춘다
        seed("1003", "itemC");
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA"), any())).thenReturn(oneItem(1001, 100));
        when(apiClient.searchMarketItems(eq("50010"), eq("itemC"), any())).thenReturn(oneItem(1003, 300));
        when(apiClient.searchMarketItems(eq("50010"), eq("itemB"), any())).thenAnswer(inv -> {
            Thread.sleep(10_000); // 호출별 타임아웃보다 훨씬 길다
            return oneItem(1002, 200);
        });

        collector(2, 4).collectTick(); // 호출별 2초가 멈춤을 제한하고, 전체 4초가 안전장치다

        assertThat(priceSnapshotRepository.findAll()).hasSize(2);
        Long idA = trackedItemRepository.findByExternalItemId("1001").orElseThrow().getId();
        Long idB = trackedItemRepository.findByExternalItemId("1002").orElseThrow().getId();
        Long idC = trackedItemRepository.findByExternalItemId("1003").orElseThrow().getId();
        assertThat(priceSnapshotRepository.existsByTrackedItem_IdAndCollectedAt(idA, EXPECTED_COLLECTED_AT)).isTrue();
        assertThat(priceSnapshotRepository.existsByTrackedItem_IdAndCollectedAt(idC, EXPECTED_COLLECTED_AT)).isTrue();
        assertThat(priceSnapshotRepository.existsByTrackedItem_IdAndCollectedAt(idB, EXPECTED_COLLECTED_AT)).isFalse();

        CollectionRun run = latestRun();
        assertThat(run.getItemsAttempted()).isEqualTo(3);
        assertThat(run.getItemsSucceeded()).isEqualTo(2);
        assertThat(run.getItemsFailed()).isEqualTo(1);
        assertThat(run.getStatus()).isEqualTo("PARTIAL_SUCCESS");
    }

    @Test
    void tradeConditionItemsShareOneSearchAndAMissingConditionIsNoListingNotAFailure() {
        // 2부 주문서: 같은 Id·이름의 거래 조건 0/1/2 품목(V11). 검색 결과엔 조건 0과 2만 매물이 있다.
        TrackedItem t0 = trackedItemRepository.save(scroll(0));
        TrackedItem t1 = trackedItemRepository.save(scroll(1));
        TrackedItem t2 = trackedItemRepository.save(scroll(2));
        when(apiClient.searchMarketItems(eq("250020"), eq("5등급 귀걸이 마력 주입 주문서"), any()))
                .thenReturn(new MarketItemsResponse(1, 10, 2, List.of(
                        new MarketItem(66112744, "5등급 귀걸이 마력 주입 주문서", 136666L, 177791.9, 140000L, 2),
                        new MarketItem(66112744, "5등급 귀걸이 마력 주입 주문서", 130000L, 176297.0, 131000L, 0))));

        collector(2, 3).collectTick();

        // 검색은 한 번만(공유 레이트리밋 예산), 각 품목은 자기 거래 조건의 행으로 매칭.
        verify(apiClient).searchMarketItems(eq("250020"), eq("5등급 귀걸이 마력 주입 주문서"), any());
        // 다음 수집 몫도 품목 수(3)가 아니라 호출 수(1)로, 이번 호출이 끝난 뒤에 남긴다(D5).
        InOrder order = inOrder(apiClient, apiCallGate);
        order.verify(apiClient).searchMarketItems(any(), any(), any());
        order.verify(apiCallGate).reserveForNextCollection(1, Duration.ofMinutes(10));
        assertThat(priceSnapshotRepository.findAll())
                .extracting(snap -> snap.getTrackedItem().getId(), PriceSnapshot::getMinPrice,
                        PriceSnapshot::getRecentPrice)
                .containsExactlyInAnyOrder(
                        tuple(t0.getId(), 130000L, 131000L),
                        tuple(t2.getId(), 136666L, 140000L));
        assertThat(priceSnapshotRepository.existsByTrackedItem_IdAndCollectedAt(t1.getId(), EXPECTED_COLLECTED_AT))
                .isFalse();

        // 조건 1은 "지금 매물 없음"이라 실패가 아니다 — 1등급 주문서처럼 흔한 상황이 PARTIAL_SUCCESS를 만들면 안 된다.
        CollectionRun run = latestRun();
        assertThat(run.getItemsAttempted()).isEqualTo(3);
        assertThat(run.getItemsSucceeded()).isEqualTo(2);
        assertThat(run.getItemsFailed()).isEqualTo(0);
        assertThat(run.getStatus()).isEqualTo("SUCCESS");
    }

    private static TrackedItem scroll(int tradeRemainCount) {
        return new TrackedItem("66112744", "5등급 귀걸이 마력 주입 주문서", "250020", null, "주문서", "MATERIAL",
                tradeRemainCount);
    }

    @Test
    void tickReportsSucceededCountToHeartbeat() {
        seed("1001", "itemA");
        seed("1002", "itemB");
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA"), any())).thenReturn(oneItem(1001, 100));
        when(apiClient.searchMarketItems(eq("50010"), eq("itemB"), any())).thenReturn(oneItem(1002, 200));

        collector(2, 3).collectTick();

        // dead-man switch에는 이번 틱의 succeeded 건수를 넘긴다(MONITORING §4).
        verify(heartbeat).report(2);
    }

    @Test
    void emptyWatchlistReportsZeroToHeartbeatDespiteFalseSuccessStatus() {
        // 활성 품목 없음 -> succeeded == items.size() == 0이라 *거짓* SUCCESS 실행이 기록된다(알려진
        // application-prod.yml:6-8 경계 사례). 그래도 heartbeat는 0을 보고해 정상 URL이 아니라 /fail로 ping을
        // 보내야 한다. ping 규칙이 `status`가 아니라 `succeeded`를 기준으로 삼는 이유가 바로 이것이다(§4).
        collector(2, 3).collectTick();

        CollectionRun run = latestRun();
        assertThat(run.getItemsAttempted()).isEqualTo(0);
        assertThat(run.getStatus()).isEqualTo("SUCCESS"); // 믿지 않기로 한 거짓 양성
        verify(heartbeat).report(0);                       // ...그래도 실패로 보고된다
    }

    private CollectionRun latestRun() {
        List<CollectionRun> runs = collectionRunRepository.findAll();
        return runs.get(runs.size() - 1);
    }
}
