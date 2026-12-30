package com.lostark.tracker.price.controller;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.dto.PricePoint;
import com.lostark.tracker.price.dto.TimelineResponse;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code /prices}의 서버 측 자동 다운샘플링(API-04, Success Criterion 4, D-07/08/09)을 Testcontainers에서 증명한다.
 * 원본 점 수가 N(약 500)을 넘는 기간은 {@code sampleCount}와 {@code downsampled:true}가 있는, 개수가 제한된
 * {@code avg(min_price)} {@code date_trunc} 버킷으로 돌아온다. 작은 기간은 {@code downsampled:false}인 원본으로
 * 돌아온다. 어느 쪽이든 events 배열은 전체를 반환한다(이벤트는 다운샘플링하지 않는다).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class DownsamplePricesIT extends PostgresRedisContainers {

    @Autowired
    TestRestTemplate rest;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;

    private static final OffsetDateTime START = OffsetDateTime.parse("2026-06-21T15:00:00Z");

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        gameEventRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    @Test
    void largeRangeAutoDownsamplesToHourlyAverageBuckets() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
        // 10시간 동안 1분 간격의 원본 점 600개(> N=500 -> 다운샘플). 시간마다 60개 점의 가격이
        // (hourIndex+1)*100으로 같으므로, 버킷의 avg(min_price)는 정확히 그 가격이다.
        List<PriceSnapshot> seed = new ArrayList<>();
        for (int i = 0; i < 600; i++) {
            OffsetDateTime at = START.plusMinutes(i);
            long price = (i / 60 + 1) * 100L;
            seed.add(new PriceSnapshot(item, at, price, at));
        }
        priceSnapshotRepository.saveAll(seed);
        gameEventRepository.save(new GameEvent(EventType.MAJOR_UPDATE, "patch", START.plusHours(2), null));

        OffsetDateTime to = START.plusHours(10); // 600개 점을 모두 포함한다
        ResponseEntity<TimelineResponse> resp = getTimeline(item.getId(), START, to);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        TimelineResponse body = resp.getBody();
        assertThat(body).isNotNull();
        assertThat(body.downsampled()).isTrue();
        assertThat(body.bucketWidth()).isEqualTo("hour");
        // 서로 다른 시간 버킷 10개로, 상한 N=500보다 훨씬 적다.
        assertThat(body.snapshots()).hasSize(10);
        assertThat(body.snapshots().size()).isLessThanOrEqualTo(500);
        // 첫 버킷은 정각에 시작하고, 0번째 시간의 표본 60개 가격(100)을 평균한다.
        PricePoint firstBucket = body.snapshots().get(0);
        assertThat(firstBucket.collectedAt().toInstant()).isEqualTo(START.toInstant());
        assertThat(firstBucket.minPrice()).isEqualTo(100L);
        assertThat(firstBucket.sampleCount()).isEqualTo(60);
        // 모든 버킷에 표본 수가 있고, 버킷은 오름차순이다.
        assertThat(body.snapshots()).allSatisfy(p -> assertThat(p.sampleCount()).isPositive());
        assertThat(body.snapshots()).extracting(p -> p.collectedAt().toInstant()).isSorted();
        // 이벤트는 전체를 반환하며 절대 다운샘플링하지 않는다.
        assertThat(body.events()).hasSize(1);
    }

    /**
     * 30일처럼 긴 기간은 하루씩 묶는데, 하루는 한국 자정에 시작해야 한다. UTC 자정(한국 오전 9시)에 끊으면 다음 날
     * 새벽 가격이 전날 평균에 섞인다.
     */
    @Test
    void longRangeIsGroupedByKoreanDays() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
        // 한국 시간 6월 22일 0시(START)부터 30일 동안 한 시간마다 하나씩. 가격은 한국 날짜가 바뀔 때마다 100씩 오른다.
        List<PriceSnapshot> seed = new ArrayList<>();
        for (int hour = 0; hour < 30 * 24; hour++) {
            OffsetDateTime at = START.plusHours(hour);
            seed.add(new PriceSnapshot(item, at, (hour / 24 + 1) * 100L, at));
        }
        priceSnapshotRepository.saveAll(seed);

        ResponseEntity<TimelineResponse> resp = getTimeline(item.getId(), START, START.plusDays(30));

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        TimelineResponse body = resp.getBody();
        assertThat(body).isNotNull();
        assertThat(body.bucketWidth()).isEqualTo("day");
        assertThat(body.snapshots()).hasSize(30);
        for (int day = 0; day < 30; day++) {
            PricePoint point = body.snapshots().get(day);
            assertThat(point.collectedAt().toInstant()).isEqualTo(START.plusDays(day).toInstant());
            assertThat(point.minPrice()).isEqualTo((day + 1) * 100L);
            assertThat(point.sampleCount()).isEqualTo(24);
        }
    }

    @Test
    void smallRangeReturnsRawPointsNotDownsampled() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
        snap(item, START, 100);
        snap(item, START.plusMinutes(1), 200);
        snap(item, START.plusMinutes(2), 300);
        gameEventRepository.save(new GameEvent(EventType.LOA_ON, "minor", START.plusMinutes(1), null));

        ResponseEntity<TimelineResponse> resp = getTimeline(item.getId(), START, START.plusHours(1));

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        TimelineResponse body = resp.getBody();
        assertThat(body).isNotNull();
        assertThat(body.downsampled()).isFalse();
        assertThat(body.bucketWidth()).isNull();
        assertThat(body.snapshots()).extracting(p -> p.minPrice()).containsExactly(100L, 200L, 300L);
        // 원본 점에는 sampleCount가 없다.
        assertThat(body.snapshots()).allSatisfy(p -> assertThat(p.sampleCount()).isNull());
        // 원본인 경우에도 events 배열이 있고 그대로다.
        assertThat(body.events()).hasSize(1);
    }

    /** 가격이 비어 있는 기록은 그래프에 그릴 값이 없다. 한 시간이 모두 비었다고 조회 전체가 실패하면 안 된다. */
    @Test
    void hourWithoutAnyPriceIsLeftOutOfTheBuckets() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
        // 0번째 시간은 앞의 30개만 가격이 있고, 1번째 시간은 60개가 모두 비었다. 나머지는 가격이 있다.
        List<PriceSnapshot> seed = new ArrayList<>();
        for (int i = 0; i < 600; i++) {
            OffsetDateTime at = START.plusMinutes(i);
            boolean blank = i >= 30 && i < 120;
            seed.add(new PriceSnapshot(item, at, blank ? null : 100L, at));
        }
        priceSnapshotRepository.saveAll(seed);

        ResponseEntity<TimelineResponse> resp = getTimeline(item.getId(), START, START.plusHours(10));

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().downsampled()).isTrue();
        assertThat(resp.getBody().snapshots()).hasSize(9);
        assertThat(resp.getBody().snapshots()).extracting(p -> p.collectedAt().toInstant())
                .doesNotContain(START.plusHours(1).toInstant());
        // 화면이 표본 수로 하루 평균을 내므로, 가격이 있는 기록만 세야 한다.
        assertThat(resp.getBody().snapshots().get(0).sampleCount()).isEqualTo(30);
        assertThat(resp.getBody().snapshots().get(0).minPrice()).isEqualTo(100L);
    }

    @Test
    void rawPointsWithoutAPriceAreLeftOut() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
        snap(item, START, 100);
        priceSnapshotRepository.save(new PriceSnapshot(item, START.plusMinutes(1), null, START.plusMinutes(1)));
        snap(item, START.plusMinutes(2), 300);

        ResponseEntity<TimelineResponse> resp = getTimeline(item.getId(), START, START.plusHours(1));

        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().snapshots()).extracting(PricePoint::minPrice).containsExactly(100L, 300L);
    }

    private ResponseEntity<TimelineResponse> getTimeline(long itemId, OffsetDateTime from, OffsetDateTime to) {
        return rest.getForEntity(
                "/api/items/{id}/prices?from={from}&to={to}", TimelineResponse.class,
                itemId, from.toString(), to.toString());
    }

    private void snap(TrackedItem item, OffsetDateTime collectedAt, long minPrice) {
        priceSnapshotRepository.save(new PriceSnapshot(item, collectedAt, minPrice, collectedAt));
    }
}
