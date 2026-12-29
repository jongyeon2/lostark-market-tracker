package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.repository.CollectionItemResultRepository;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.lostark.ratelimit.ApiCallGate;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.price.service.LatestPriceCache;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 배포 직후 첫 틱의 판단을 검증한다: 이전 프로세스가 1분 안에 성공으로 수집을 끝냈으면 건너뛰고, 그 밖에는 모두
 * 수집한다. 두 수집이 1분 안에 겹치면 API 한도(분당 100회)를 넘기 때문이다.
 */
class PriceCollectorScheduleTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-29T03:09:26Z");

    private final TrackedItemRepository trackedItemRepository = mock(TrackedItemRepository.class);
    private final CollectionRunRepository collectionRunRepository = mock(CollectionRunRepository.class);

    private final PriceCollector collector = new PriceCollector(mock(ItemFetchService.class), trackedItemRepository,
            mock(PriceSnapshotRepository.class), collectionRunRepository,
            mock(CollectionItemResultRepository.class), mock(LatestPriceCache.class),
            mock(BackfillCaptureService.class), mock(CollectionHeartbeat.class), mock(ApiCallGate.class),
            Clock.fixed(NOW.toInstant(), ZoneOffset.UTC), 2, 3, 600_000);

    @ParameterizedTest(name = "{0}, {1}초 전에 끝남 -> 수집 {2}")
    @CsvSource({
            "SUCCESS,          0,   false",
            "SUCCESS,          59,  false",
            "SUCCESS,          60,  true",
            "SUCCESS,          600, true",
            "SUCCESS,          -5,  true",
            "PARTIAL_SUCCESS,  10,  true",
            "FAILED,           10,  true",
    })
    void skipsOnlyWhenThePreviousRunJustSucceeded(String status, long finishedSecondsAgo, boolean collects) {
        OffsetDateTime finishedAt = NOW.minusSeconds(finishedSecondsAgo);
        givenLatestRun(new CollectionRun(finishedAt.minusSeconds(20), finishedAt, 88, 82, 0, status));

        collector.scheduledTick();

        verifyCollected(collects);
    }

    /** 품목이 하나도 없던 수집은 SUCCESS로 남지만 가져온 시세가 없다. */
    @Test
    void collectsWhenThePreviousRunHadNoItems() {
        givenLatestRun(new CollectionRun(NOW.minusSeconds(11), NOW.minusSeconds(10), 0, 0, 0, "SUCCESS"));

        collector.scheduledTick();

        verifyCollected(true);
    }

    @Test
    void collectsWhenThePreviousRunWasInterrupted() {
        givenLatestRun(new CollectionRun(NOW.minusSeconds(30), null, 88, 0, 0, "RUNNING"));

        collector.scheduledTick();

        verifyCollected(true);
    }

    @Test
    void collectsWhenThereIsNoPreviousRun() {
        givenLatestRun(null);

        collector.scheduledTick();

        verifyCollected(true);
    }

    private void givenLatestRun(CollectionRun run) {
        when(collectionRunRepository.findTopByOrderByStartedAtDesc()).thenReturn(Optional.ofNullable(run));
        when(collectionRunRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(trackedItemRepository.findByActiveTrue()).thenReturn(List.of());
    }

    private void verifyCollected(boolean collected) {
        if (collected) {
            verify(trackedItemRepository).findByActiveTrue();
        } else {
            verify(trackedItemRepository, never()).findByActiveTrue();
            verify(collectionRunRepository, never()).save(any());
        }
    }
}
