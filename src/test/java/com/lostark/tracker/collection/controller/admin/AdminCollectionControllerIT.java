package com.lostark.tracker.collection.controller.admin;

import com.lostark.tracker.collection.domain.CollectionItemResult;
import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.domain.ItemOutcome;
import com.lostark.tracker.collection.dto.CollectionRunResponse;
import com.lostark.tracker.collection.dto.MissingPriceResponse;
import com.lostark.tracker.collection.dto.MissingPricesResponse;
import com.lostark.tracker.collection.repository.CollectionItemResultRepository;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.AdminAuth;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** 관리자 화면의 수집 현황 두 가지를 실제 PostgreSQL에서 확인한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class AdminCollectionControllerIT extends PostgresRedisContainers {

    private static final OffsetDateTime NOW = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES);

    @Autowired
    TestRestTemplate rest;
    @Autowired
    CollectionRunRepository collectionRunRepository;
    @Autowired
    CollectionItemResultRepository itemResultRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;

    @Value("${admin.api.secret:test-admin-secret}")
    String adminSecret;

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        collectionRunRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    @Test
    void recentRunsCoverTheLastDayAndSkipUnfinishedOnes() {
        saveRun(NOW.minusHours(25), 88, 88, 0, "SUCCESS");
        saveRun(NOW.minusMinutes(20), 88, 83, 0, "SUCCESS");
        CollectionRun limited = saveRun(NOW.minusMinutes(10), 88, 80, 3, "PARTIAL_SUCCESS");
        limited.setSummaryMessage("RATE_LIMITED");
        collectionRunRepository.save(limited);
        collectionRunRepository.save(new CollectionRun(NOW, null, 88, 0, 0, "RUNNING"));

        CollectionRunResponse[] runs = get("/api/admin/collection/runs", CollectionRunResponse[].class);

        assertThat(runs)
                .extracting(run -> run.startedAt().toInstant(), CollectionRunResponse::status,
                        CollectionRunResponse::succeeded, CollectionRunResponse::noListing, CollectionRunResponse::failed,
                        CollectionRunResponse::reason)
                .containsExactly(
                        tuple(NOW.minusMinutes(20).toInstant(), "SUCCESS", 83, 5, 0, null),
                        tuple(NOW.minusMinutes(10).toInstant(), "PARTIAL_SUCCESS", 80, 5, 3, "RATE_LIMITED"));
    }

    @Test
    void missingPricesTellWhyAndWhenTheLastPriceCame() {
        TrackedItem fine = saveItem("1", "유물 원한 각인서", null);
        TrackedItem neverSold = saveItem("2", "1등급 목걸이 마력 주입 주문서", 2);
        TrackedItem soldBefore = saveItem("3", "2등급 반지 마력 주입 주문서", 2);
        TrackedItem noBuyout = saveItem("4", "입찰만 있는 품목", null);
        TrackedItem broken = saveItem("5", "유물 아드레날린 각인서", null);
        TrackedItem removed = saveItem("6", "명단에서 뺀 품목", null);
        removed.setActive(false);
        trackedItemRepository.save(removed);
        savePrice(soldBefore, NOW.minusDays(2), 100L);
        savePrice(soldBefore, NOW.minusDays(1), null); // 가격 없는 기록은 마지막 시세로 치지 않는다
        savePrice(broken, NOW.minusMinutes(20), 200L);

        CollectionRun before = saveRun(NOW.minusMinutes(20), 6, 6, 0, "SUCCESS");
        saveResult(before, fine, ItemOutcome.ERROR, null); // 지난 수집의 오류는 보지 않는다
        CollectionRun latest = saveRun(NOW.minusMinutes(10), 6, 2, 2, "PARTIAL_SUCCESS");
        saveResult(latest, fine, ItemOutcome.SUCCESS, 300L);
        saveResult(latest, neverSold, ItemOutcome.NO_LISTING, null);
        saveResult(latest, soldBefore, ItemOutcome.NO_LISTING, null);
        saveResult(latest, noBuyout, ItemOutcome.SUCCESS, null);
        saveResult(latest, broken, ItemOutcome.TIMEOUT, null);
        saveResult(latest, removed, ItemOutcome.NOT_FOUND, null);

        saveRun(NOW, 6, 6, 0, "SUCCESS"); // 품목별 결과를 저장하지 못한 수집은 건너뛴다

        MissingPricesResponse missing = get("/api/admin/collection/missing-prices", MissingPricesResponse.class);

        assertThat(missing.collectedAt().toInstant()).isEqualTo(NOW.minusMinutes(10).toInstant());
        Instant never = null;
        assertThat(missing.items())
                .extracting(MissingPriceResponse::name, MissingPriceResponse::tradeRemainCount,
                        MissingPriceResponse::reason, MissingPriceResponse::lastPricedAt)
                .containsExactly(
                        tuple("유물 아드레날린 각인서", null, ItemOutcome.TIMEOUT, NOW.minusMinutes(20).toInstant()),
                        tuple("2등급 반지 마력 주입 주문서", 2, ItemOutcome.NO_LISTING, NOW.minusDays(2).toInstant()),
                        tuple("1등급 목걸이 마력 주입 주문서", 2, ItemOutcome.NO_LISTING, never),
                        tuple("입찰만 있는 품목", null, ItemOutcome.NO_LISTING, never));
    }

    @Test
    void bothAreEmptyBeforeTheFirstCollection() {
        assertThat(get("/api/admin/collection/runs", CollectionRunResponse[].class)).isEmpty();
        assertThat(get("/api/admin/collection/missing-prices", MissingPricesResponse.class))
                .isEqualTo(new MissingPricesResponse(null, List.of()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/admin/collection/runs", "/api/admin/collection/missing-prices"})
    void requiresTheAdminSecret(String path) {
        assertThat(rest.getForEntity(path, String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private <T> T get(String path, Class<T> type) {
        return rest.exchange(path, HttpMethod.GET, AdminAuth.entity(adminSecret), type).getBody();
    }

    private CollectionRun saveRun(OffsetDateTime startedAt, int attempted, int succeeded, int failed, String status) {
        return collectionRunRepository.save(
                new CollectionRun(startedAt, startedAt.plusSeconds(2), attempted, succeeded, failed, status));
    }

    private TrackedItem saveItem(String externalItemId, String name, Integer tradeRemainCount) {
        return trackedItemRepository.save(
                new TrackedItem(externalItemId, name, "40000", null, null, null, tradeRemainCount));
    }

    private void savePrice(TrackedItem item, OffsetDateTime collectedAt, Long minPrice) {
        priceSnapshotRepository.save(new PriceSnapshot(item, collectedAt, minPrice, collectedAt));
    }

    private void saveResult(CollectionRun run, TrackedItem item, ItemOutcome outcome, Long minPrice) {
        itemResultRepository.save(new CollectionItemResult(run.getId(), item.getId(), outcome, minPrice));
    }
}
