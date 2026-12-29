package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.domain.ApiRawResponse;
import com.lostark.tracker.collection.domain.CollectionItemResult;
import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.domain.ItemOutcome;
import com.lostark.tracker.collection.repository.ApiRawResponseRepository;
import com.lostark.tracker.collection.repository.CollectionItemResultRepository;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/** 30일이 지난 기록만 지우고, 시세와 수집 실행 기록은 남긴다는 것을 검증한다(D2). */
@SpringBootTest
class CollectionRecordCleanerIT extends PostgresRedisContainers {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2027-02-01T05:00:00Z");

    @Autowired
    ApiRawResponseRepository rawResponseRepository;
    @Autowired
    CollectionItemResultRepository itemResultRepository;
    @Autowired
    CollectionRunRepository collectionRunRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;

    @BeforeEach
    void clean() {
        rawResponseRepository.deleteAll();
        priceSnapshotRepository.deleteAll();
        collectionRunRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    @Test
    void deletesOnlyRecordsOlderThanThirtyDays() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
        recordTickAt(NOW.minusDays(30).minusMinutes(1), item);
        Long keptRunId = recordTickAt(NOW.minusDays(30).plusMinutes(1), item);

        new CollectionRecordCleaner(rawResponseRepository, itemResultRepository,
                Clock.fixed(NOW.toInstant(), ZoneOffset.UTC)).deleteExpired();

        assertThat(rawResponseRepository.findAll()).extracting(ApiRawResponse::getCollectionRunId)
                .containsExactly(keptRunId);
        assertThat(itemResultRepository.findAll()).extracting(CollectionItemResult::getCollectionRunId)
                .containsExactly(keptRunId);
        assertThat(priceSnapshotRepository.count()).isEqualTo(2);
        assertThat(collectionRunRepository.count()).isEqualTo(2);
    }

    private Long recordTickAt(OffsetDateTime at, TrackedItem item) {
        Long runId = collectionRunRepository.save(new CollectionRun(at, at, 1, 1, 0, "SUCCESS")).getId();
        rawResponseRepository.save(new ApiRawResponse(at, "POST /markets/items", "50010:itemA", 200, "{}", runId));
        itemResultRepository.save(new CollectionItemResult(runId, item.getId(), ItemOutcome.SUCCESS, 100L));
        priceSnapshotRepository.save(new PriceSnapshot(item, at, 100L, null, at));
        return runId;
    }
}
