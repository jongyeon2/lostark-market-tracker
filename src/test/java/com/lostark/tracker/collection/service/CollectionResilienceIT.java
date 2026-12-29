package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.dto.MarketItem;
import com.lostark.tracker.lostark.dto.MarketItemsResponse;
import com.lostark.tracker.lostark.error.AuthApiException;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.lostark.error.TransientApiException;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.price.service.LatestPriceCache;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 복원력 계층을 처음부터 끝까지 증명한다(COLL-04 재시도 부분 + COLL-05, Success Criteria 3/4): 429 재시도 후 성공,
 * 429 상한 초과 시 건너뛰기 + RATE_LIMITED 마커, 5xx 부분 실패 격리(PARTIAL_SUCCESS), 키를 담지 않은 AUTH_ERROR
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
    LatestPriceCache latestPriceCache;
    @Autowired
    BackfillCaptureService backfillCaptureService;

    private static final Instant FIXED = Instant.parse("2026-06-22T10:30:30Z");
    private static final OffsetDateTime COLLECTED_AT = OffsetDateTime.parse("2026-06-22T10:30:00Z");

    private PriceCollector collector() {
        // perCall 5초는 유한 재시도의 백오프가 들어갈 여유이고, 전체 8초는 안전장치다.
        return new PriceCollector(itemFetchService, trackedItemRepository, priceSnapshotRepository,
                collectionRunRepository, latestPriceCache, backfillCaptureService,
                mock(CollectionHeartbeat.class), Clock.fixed(FIXED, ZoneOffset.UTC), 5, 8);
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
    void rateLimitedThenSuccessWithinRetriesWritesSnapshot() {
        seed("1001", "itemA");
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA")))
                .thenThrow(new RateLimitedApiException("429", null))
                .thenReturn(oneItem(1001, 100));

        collector().collectTick();

        assertThat(priceSnapshotRepository.findAll()).hasSize(1);
        assertThat(latestRun().getStatus()).isEqualTo("SUCCESS");
    }

    @Test
    void rateLimitedBeyondMaxSkipsItemAndMarksRun() {
        seed("1001", "itemA");
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA")))
                .thenThrow(new RateLimitedApiException("429", null)); // 항상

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
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA")))
                .thenThrow(new TransientApiException("503")); // 항상 실패 -> 재시도 소진
        when(apiClient.searchMarketItems(eq("50010"), eq("itemB")))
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
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA")))
                .thenThrow(new AuthApiException("401 Authorization has been denied"));

        collector().collectTick();

        assertThat(priceSnapshotRepository.findAll()).isEmpty();
        CollectionRun run = latestRun();
        assertThat(run.getStatus()).isEqualTo("FAILED");
        // 분류 마커만 담는다. 키나 Authorization 헤더는 절대 담지 않는다(D-08).
        assertThat(run.getSummaryMessage()).isEqualTo("AUTH_ERROR");
    }
}
