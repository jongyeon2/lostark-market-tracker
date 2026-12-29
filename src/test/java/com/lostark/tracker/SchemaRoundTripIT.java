package com.lostark.tracker;

import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.dto.TrackedItemResponse;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 확정한 4개 테이블 모델을 실제 Postgres(Testcontainers)에서 처음부터 끝까지 증명한다: DATA-01(UNIQUE 멱등성),
 * DATA-02(TIMESTAMPTZ UTC 왕복), DATA-03(저장한 품목을 실제 HTTP로 조회), DATA-04(collection_run 기록).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class SchemaRoundTripIT extends PostgresRedisContainers {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private TrackedItemRepository trackedItemRepository;

    @Autowired
    private PriceSnapshotRepository priceSnapshotRepository;

    @Autowired
    private CollectionRunRepository collectionRunRepository;

    @BeforeEach
    void clean() {
        // 자식(FK)을 먼저 지우고 부모를 지운다. 테스트는 @Transactional이 아니다(RANDOM_PORT 서버 스레드).
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
        collectionRunRepository.deleteAll();
    }

    @Test
    void itemInsertedAndReadBackViaHttp() {
        trackedItemRepository.save(new TrackedItem("66130141", "아비도스 융화 재료", "ENHANCEMENT"));

        ResponseEntity<TrackedItemResponse[]> listed =
                restTemplate.getForEntity("/api/items", TrackedItemResponse[].class);

        assertThat(listed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listed.getBody())
                .extracting(TrackedItemResponse::externalItemId, TrackedItemResponse::displayName)
                .contains(tuple("66130141", "아비도스 융화 재료"));
    }

    @Test
    void timestamptzRoundTripsAsUtcInstant() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("utc-1", "UTC item", "ENHANCEMENT"));
        // 2026-01-01T15:00Z == 2026-01-02 00:00 KST. 9시간 오차 버그가 있으면 드러나는 KST 자정 경계다.
        OffsetDateTime collectedAt = OffsetDateTime.of(2026, 1, 1, 15, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime fetchedAt = OffsetDateTime.of(2026, 1, 1, 15, 0, 7, 0, ZoneOffset.UTC);

        PriceSnapshot saved = priceSnapshotRepository.save(new PriceSnapshot(item, collectedAt, 1234L, fetchedAt));
        PriceSnapshot read = priceSnapshotRepository.findById(saved.getId()).orElseThrow();

        assertThat(read.getCollectedAt().toInstant()).isEqualTo(collectedAt.toInstant());
        assertThat(read.getFetchedAt().toInstant()).isEqualTo(fetchedAt.toInstant());
        assertThat(read.getMinPrice()).isEqualTo(1234L);
    }

    @Test
    void duplicateSnapshotViolatesUniqueConstraint() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("dup-1", "Dup item", "ENHANCEMENT"));
        OffsetDateTime tick = OffsetDateTime.of(2026, 2, 1, 0, 0, 0, 0, ZoneOffset.UTC);

        priceSnapshotRepository.saveAndFlush(new PriceSnapshot(item, tick, 100L, tick));

        // 같은 (tracked_item_id, collected_at) -> DB UNIQUE 위반(DATA-01 멱등성).
        assertThrows(DataIntegrityViolationException.class, () ->
                priceSnapshotRepository.saveAndFlush(new PriceSnapshot(item, tick, 200L, tick)));
    }

    @Test
    void collectionRunRecordsStartFinishAndCounts() {
        OffsetDateTime started = OffsetDateTime.of(2026, 3, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime finished = started.plusMinutes(2);

        CollectionRun saved = collectionRunRepository.save(
                new CollectionRun(started, finished, 10, 9, 1, "SUCCESS"));
        CollectionRun read = collectionRunRepository.findById(saved.getId()).orElseThrow();

        assertThat(read.getItemsAttempted()).isEqualTo(10);
        assertThat(read.getItemsSucceeded()).isEqualTo(9);
        assertThat(read.getItemsFailed()).isEqualTo(1);
        assertThat(read.getStatus()).isEqualTo("SUCCESS");
        assertThat(read.getStartedAt().toInstant()).isEqualTo(started.toInstant());
        assertThat(read.getFinishedAt().toInstant()).isEqualTo(finished.toInstant());
    }
}
