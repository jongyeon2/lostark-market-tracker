package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.domain.CollectionItemResult;
import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.domain.ItemOutcome;
import com.lostark.tracker.collection.repository.CollectionItemResultRepository;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.dto.MarketItem;
import com.lostark.tracker.lostark.dto.MarketItemsResponse;
import com.lostark.tracker.lostark.error.AuthApiException;
import com.lostark.tracker.lostark.error.NonRetryableApiException;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.lostark.error.TransientApiException;
import com.lostark.tracker.lostark.ratelimit.ApiCallGate;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.price.service.LatestPriceCache;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 복원력 계층을 처음부터 끝까지 증명한다(COLL-04 재시도 부분 + COLL-05, Success Criteria 3/4): 일시 오류 재시도 후
 * 성공, 호출 제한 시 건너뛰기 + RATE_LIMITED 마커, 5xx 부분 실패 격리(PARTIAL_SUCCESS), 키를 담지 않은 AUTH_ERROR
 * 마커로 끝나는 401 치명적 인증 오류 수렴.
 */
@SpringBootTest
class CollectionResilienceIT extends PostgresRedisContainers {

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

    private static final Instant FIXED = Instant.parse("2026-06-22T10:30:30Z");
    private static final OffsetDateTime COLLECTED_AT = OffsetDateTime.parse("2026-06-22T10:30:00Z");

    private PriceCollector collector() {
        // perCall 5초는 유한 재시도의 백오프가 들어갈 여유이고, 전체 8초는 안전장치다.
        return collector(itemResultRepository, 5, 8);
    }

    private PriceCollector collector(CollectionItemResultRepository itemResults, long perCallSeconds,
                                     long overallSeconds) {
        return new PriceCollector(itemFetchService, trackedItemRepository, priceSnapshotRepository,
                collectionRunRepository, itemResults, latestPriceCache, backfillCaptureService,
                mock(CollectionHeartbeat.class), mock(ApiCallGate.class), Clock.fixed(FIXED, ZoneOffset.UTC), perCallSeconds, overallSeconds, 600_000);
    }

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        collectionRunRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    private void seed(String externalId, String name) {
        trackedItemRepository.save(new TrackedItem(externalId, name, "50010"));
    }

    private static MarketItemsResponse oneItem(long id, long price) {
        return new MarketItemsResponse(1, 10, 1, List.of(new MarketItem(id, "item" + id, price, null)));
    }

    private CollectionRun latestRun() {
        List<CollectionRun> runs = collectionRunRepository.findAll();
        return runs.get(runs.size() - 1);
    }

    @Test
    void transientThenSuccessWithinRetriesWritesSnapshot() {
        seed("1001", "itemA");
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA"), any()))
                .thenThrow(new TransientApiException("503"))
                .thenReturn(oneItem(1001, 100));

        collector().collectTick();

        assertThat(priceSnapshotRepository.findAll()).hasSize(1);
        assertThat(latestRun().getStatus()).isEqualTo("SUCCESS");
    }

    @Test
    void rateLimitedSkipsItemAndMarksRun() {
        seed("1001", "itemA");
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA"), any()))
                .thenThrow(new RateLimitedApiException("429"));

        collector().collectTick();

        assertThat(priceSnapshotRepository.findAll()).isEmpty();
        CollectionRun run = latestRun();
        assertThat(run.getItemsFailed()).isEqualTo(1);
        assertThat(run.getStatus()).isEqualTo("FAILED");
        assertThat(run.getSummaryMessage()).isEqualTo("RATE_LIMITED");
    }

    @Test
    void oneTransientFailureYieldsPartialSuccessWithoutBlockingOthers() {
        seed("1001", "itemA");
        seed("1002", "itemB");
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA"), any()))
                .thenThrow(new TransientApiException("503")); // 항상 실패 -> 재시도 소진
        when(apiClient.searchMarketItems(eq("50010"), eq("itemB"), any()))
                .thenReturn(oneItem(1002, 200));

        collector().collectTick();

        assertThat(priceSnapshotRepository.findAll()).hasSize(1); // B만
        CollectionRun run = latestRun();
        assertThat(run.getItemsAttempted()).isEqualTo(2);
        assertThat(run.getItemsSucceeded()).isEqualTo(1);
        assertThat(run.getItemsFailed()).isEqualTo(1);
        assertThat(run.getStatus()).isEqualTo("PARTIAL_SUCCESS");
    }

    @Test
    void fatalAuthMarksRunAuthErrorIsNotRetriedAndLeaksNoKey() {
        seed("1001", "itemA");
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA"), any()))
                .thenThrow(new AuthApiException("401 Authorization has been denied"));

        collector().collectTick();

        assertThat(priceSnapshotRepository.findAll()).isEmpty();
        CollectionRun run = latestRun();
        assertThat(run.getStatus()).isEqualTo("FAILED");
        // 분류 마커만 담는다. 키나 Authorization 헤더는 절대 담지 않는다(D-08).
        assertThat(run.getSummaryMessage()).isEqualTo("AUTH_ERROR");
        assertThat(itemResultRepository.findAll()).extracting(CollectionItemResult::getOutcome)
                .containsExactly(ItemOutcome.AUTH);
    }

    @Test
    void itemsUnfinishedAtTheOverallTimeoutAreRecordedAsTimeout() {
        seed("1001", "slow");
        when(apiClient.searchMarketItems(any(), eq("slow"), any())).thenAnswer(inv -> {
            Thread.sleep(2_000);
            return oneItem(1001, 100);
        });

        collector(itemResultRepository, 5, 1).collectTick(); // 호출별 5초보다 전체 1초가 먼저 끝난다

        assertThat(itemResultRepository.findAll()).extracting(CollectionItemResult::getOutcome)
                .containsExactly(ItemOutcome.TIMEOUT);
        assertThat(latestRun().getItemsFailed()).isEqualTo(1);
    }

    @Test
    void recordsWhyEachItemHasNoPrice() {
        seed("1001", "itemA");
        seed("1002", "missing");
        seed("1003", "limited");
        seed("1004", "down");
        seed("1005", "rejected");
        seed("1006", "slow");
        seed("1007", "broken");
        trackedItemRepository.save(new TrackedItem("1008", "scroll", "50010", null, null, null, 2));
        when(apiClient.searchMarketItems(any(), eq("itemA"), any())).thenReturn(oneItem(1001, 100));
        when(apiClient.searchMarketItems(any(), eq("missing"), any())).thenReturn(oneItem(9999, 1));
        when(apiClient.searchMarketItems(any(), eq("limited"), any())).thenThrow(new RateLimitedApiException("429"));
        when(apiClient.searchMarketItems(any(), eq("down"), any())).thenThrow(new TransientApiException("503"));
        when(apiClient.searchMarketItems(any(), eq("rejected"), any())).thenThrow(new NonRetryableApiException("400"));
        when(apiClient.searchMarketItems(any(), eq("slow"), any())).thenAnswer(inv -> {
            Thread.sleep(3_000);
            return oneItem(1006, 100);
        });
        when(apiClient.searchMarketItems(any(), eq("broken"), any())).thenThrow(new IllegalStateException("parse"));
        when(apiClient.searchMarketItems(any(), eq("scroll"), any())).thenReturn(oneItem(1008, 100));

        collector(itemResultRepository, 2, 8).collectTick();

        CollectionRun run = latestRun();
        Map<Long, String> names = trackedItemRepository.findAll().stream()
                .collect(Collectors.toMap(TrackedItem::getId, TrackedItem::getDisplayName));
        assertThat(itemResultRepository.findAll())
                .allSatisfy(r -> assertThat(r.getCollectionRunId()).isEqualTo(run.getId()))
                .extracting(r -> names.get(r.getTrackedItemId()), CollectionItemResult::getOutcome,
                        CollectionItemResult::getMinPrice)
                .containsExactlyInAnyOrder(
                        tuple("itemA", ItemOutcome.SUCCESS, 100L),
                        tuple("missing", ItemOutcome.NOT_FOUND, null),
                        tuple("limited", ItemOutcome.RATE_LIMITED, null),
                        tuple("down", ItemOutcome.TRANSIENT, null),
                        tuple("rejected", ItemOutcome.CLIENT_ERROR, null),
                        tuple("slow", ItemOutcome.TIMEOUT, null),
                        tuple("broken", ItemOutcome.ERROR, null),
                        tuple("scroll", ItemOutcome.NO_LISTING, null));
        // 기록이 늘어도 실행 건수는 전과 같다: 매물 없음은 실패로 세지 않는다.
        assertThat(run.getItemsSucceeded()).isEqualTo(1);
        assertThat(run.getItemsFailed()).isEqualTo(6);
        // 서버 오류(down)가 섞여 있으면 재시도가 토큰을 쓴 결과일 수 있으므로 호출 제한으로 표시하지 않는다.
        assertThat(run.getSummaryMessage()).isNull();
    }

    @Test
    void collectionStillSucceedsWhenItemResultsCannotBeSaved() {
        seed("1001", "itemA");
        when(apiClient.searchMarketItems(any(), eq("itemA"), any())).thenReturn(oneItem(1001, 100));
        CollectionItemResultRepository broken = mock(CollectionItemResultRepository.class);
        when(broken.saveAll(any())).thenThrow(new DataAccessResourceFailureException("disk full"));

        collector(broken, 5, 8).collectTick();

        assertThat(priceSnapshotRepository.findAll()).hasSize(1);
        assertThat(latestRun().getStatus()).isEqualTo("SUCCESS");
    }
}
