package com.lostark.tracker.price.service;

import com.lostark.tracker.collection.repository.CollectionItemResultRepository;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.collection.service.BackfillCaptureService;
import com.lostark.tracker.collection.service.CollectionHeartbeat;
import com.lostark.tracker.collection.service.ItemFetchService;
import com.lostark.tracker.collection.service.PriceCollector;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.dto.TrackedItemResponse;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.dto.MarketItem;
import com.lostark.tracker.lostark.dto.MarketItemsResponse;
import com.lostark.tracker.lostark.ratelimit.ApiCallGate;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.dto.LatestPriceResponse;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 최신가 cache-aside를 Testcontainers(Postgres + Redis)에서 처음부터 끝까지 증명한다(API-02 / Success Criterion 2,
 * D-01):
 *
 * <ul>
 *   <li><b>캐시 히트 = DB 조회 0회</b> — {@code GET /latest}를 연속 두 번 호출해도 최신 스냅샷 조회는 정확히 한 번
 *   실행된다(리포지토리에 건 {@link MockitoSpyBean}이 조회 횟수를 센다). 오피스 아워 시연 포인트다.</li>
 *   <li><b>쓰기 시 제거(evict-on-write)</b> — 조회가 가격을 캐시한 뒤 수집 틱이 더 새로운 스냅샷을 저장하면 키가
 *   제거되므로, 다음 조회는 오래된 캐시가 아니라 새 가격을 반영한다.</li>
 *   <li><b>404 계약</b> — 없는 품목과, 품목은 있지만 스냅샷이 없는 경우 모두 404다.</li>
 * </ul>
 *
 * 스냅샷 시각은 KST 자정 UTC 경계(2026-06-22 00:00 KST == 2026-06-21T15:00:00Z)로 두어, Redis와 JSON을 왕복해도
 * 같은 UTC 시각인지 확인한다(9시간 오차 가드, D-11).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class LatestPriceCacheIT extends PostgresRedisContainers {

    @MockitoSpyBean
    PriceSnapshotRepository priceSnapshotRepository;
    @MockitoBean
    LostarkApiClient apiClient;

    @Autowired
    TestRestTemplate rest;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    CollectionRunRepository collectionRunRepository;
    @Autowired
    CollectionItemResultRepository itemResultRepository;
    @Autowired
    LatestPriceCache latestPriceCache;
    @Autowired
    BackfillCaptureService backfillCaptureService;
    @Autowired
    ItemFetchService itemFetchService;
    @Autowired
    RedisConnectionFactory redisConnectionFactory;
    @Autowired
    StringRedisTemplate redis;

    // 스냅샷 시각을 KST 자정으로 두어 9시간 오차를 막는다: 2026-06-22 00:00 KST == 2026-06-21T15:00:00Z.
    private static final OffsetDateTime COLLECTED_AT_1 = OffsetDateTime.parse("2026-06-21T15:00:00Z");
    // 더 나중 틱(수집기는 collected_at을 분 단위로 절삭한다) -> 2026-06-21T15:10:00Z.
    private static final Instant T2 = Instant.parse("2026-06-21T15:10:30Z");
    private static final OffsetDateTime COLLECTED_AT_2 = OffsetDateTime.parse("2026-06-21T15:10:00Z");

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        collectionRunRepository.deleteAll();
        trackedItemRepository.deleteAll();
        try (RedisConnection conn = redisConnectionFactory.getConnection()) {
            conn.serverCommands().flushDb(); // 테스트 사이에 최신가 키와 토큰 버킷 상태를 지운다
        }
        Mockito.clearInvocations(priceSnapshotRepository);
    }

    @Test
    void cacheHitServesSecondReadWithZeroDbReads() {
        TrackedItem item = seedItem("1001", "itemA");
        seedSnapshot(item, COLLECTED_AT_1, 100);
        Mockito.clearInvocations(priceSnapshotRepository); // 시드 저장은 무시하고 조회 경로의 호출만 센다

        ResponseEntity<LatestPriceResponse> first = getLatest(item.getId());
        ResponseEntity<LatestPriceResponse> second = getLatest(item.getId());

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getBody()).isNotNull();
        assertThat(second.getBody().itemId()).isEqualTo(item.getId());
        assertThat(second.getBody().minPrice()).isEqualTo(100L);
        // 같은 UTC 시각이 Redis 왕복 후에도 유지된다(9시간 오차 가드, D-11).
        assertThat(second.getBody().collectedAt().toInstant()).isEqualTo(COLLECTED_AT_1.toInstant());
        // 캐시 히트 = 두 번째 DB 조회 0회: 두 번 읽어도 최신 스냅샷 조회는 정확히 한 번 실행된다.
        verify(priceSnapshotRepository, times(1))
                .findTopByTrackedItem_IdOrderByCollectedAtDesc(item.getId());
    }

    @Test
    void evictOnWriteMakesNextReadReflectTheNewSnapshot() {
        TrackedItem item = seedItem("1001", "itemA");
        seedSnapshot(item, COLLECTED_AT_1, 100);

        // 첫 조회가 가격 100을 캐시한다.
        assertThat(getLatest(item.getId()).getBody().minPrice()).isEqualTo(100L);

        // 수집 틱이 더 새로운 스냅샷(가격 250)을 저장 -> evict-on-write가 캐시 키를 지운다.
        when(apiClient.searchMarketItems(eq("50010"), eq("itemA"), any())).thenReturn(oneItem(1001, 250));
        newCollectorAt(T2).collectTick();

        // 다음 조회는 미스가 된다 -> 오래된 캐시 100이 아니라 새 가격을 반영한다.
        LatestPriceResponse after = getLatest(item.getId()).getBody();
        assertThat(after).isNotNull();
        assertThat(after.minPrice()).isEqualTo(250L);
        assertThat(after.collectedAt().toInstant()).isEqualTo(COLLECTED_AT_2.toInstant());
    }

    /**
     * 배포나 롤백 직후에는 다른 버전이 저장한 캐시를 읽는다. 아래 글자는 Spring Boot 3.5(Jackson 2) 버전이 저장하던
     * 형식이다. 이 형식을 바꾸면 되돌린 이전 버전이 캐시를 읽지 못한다.
     */
    @Test
    void cacheKeepsTheStoredFormatOfThePreviousVersion() {
        TrackedItem item = seedItem("1001", "itemA");
        seedSnapshot(item, COLLECTED_AT_1, 100);
        String key = "item:" + item.getId() + ":latest";
        String storedByPreviousVersion = "{\"itemId\":" + item.getId() + ",\"minPrice\":100,"
                + "\"collectedAt\":\"2026-06-21T15:00:00Z\",\"iconUrl\":null,\"itemGroup\":null,\"roleGroup\":null}";

        getLatest(item.getId());
        assertThat(redis.opsForValue().get(key)).isEqualTo(storedByPreviousVersion);

        // DB의 가격(100)과 다른 값을 넣어, 응답이 DB가 아니라 캐시에서 왔음을 확인한다.
        redis.opsForValue().set(key, storedByPreviousVersion.replace("\"minPrice\":100", "\"minPrice\":777"));
        LatestPriceResponse cached = getLatest(item.getId()).getBody();
        assertThat(cached).isNotNull();
        assertThat(cached.minPrice()).isEqualTo(777L);
        assertThat(cached.collectedAt().toInstant()).isEqualTo(COLLECTED_AT_1.toInstant());
    }

    @Test
    void missingItemReturns404() {
        ResponseEntity<String> resp = rest.getForEntity("/api/items/999999/latest", String.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resp.getBody()).contains("\"status\":404");
    }

    @Test
    void existingItemWithoutSnapshotReturns404() {
        TrackedItem item = seedItem("1002", "itemB");

        ResponseEntity<String> resp =
                rest.getForEntity("/api/items/" + item.getId() + "/latest", String.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resp.getBody()).contains("\"status\":404");
    }

    @Test
    void listReturnsActiveItemsOnlyWithPublicFields() {
        TrackedItem active = seedItem("1001", "itemA");
        TrackedItem inactive = seedItem("1002", "itemB");
        inactive.setActive(false);
        trackedItemRepository.save(inactive);

        ResponseEntity<TrackedItemResponse[]> resp =
                rest.getForEntity("/api/items", TrackedItemResponse[].class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        // 활성 품목만 나온다(API-01, Success Criterion 1). 비활성 품목은 제외된다.
        assertThat(resp.getBody()).extracting(TrackedItemResponse::externalItemId).containsExactly("1001");
        TrackedItemResponse only = resp.getBody()[0];
        assertThat(only.id()).isEqualTo(active.getId());
        assertThat(only.displayName()).isEqualTo("itemA");
    }

    private TrackedItem seedItem(String externalId, String name) {
        return trackedItemRepository.save(new TrackedItem(externalId, name, "50010"));
    }

    private PriceSnapshot seedSnapshot(TrackedItem item, OffsetDateTime collectedAt, long minPrice) {
        return priceSnapshotRepository.save(new PriceSnapshot(item, collectedAt, minPrice, collectedAt));
    }

    private ResponseEntity<LatestPriceResponse> getLatest(long itemId) {
        return rest.getForEntity("/api/items/" + itemId + "/latest", LatestPriceResponse.class);
    }

    private PriceCollector newCollectorAt(Instant instant) {
        return new PriceCollector(itemFetchService, trackedItemRepository, priceSnapshotRepository,
                collectionRunRepository, itemResultRepository, latestPriceCache, backfillCaptureService,
                Mockito.mock(CollectionHeartbeat.class), Mockito.mock(ApiCallGate.class), Clock.fixed(instant, ZoneOffset.UTC), 2, 3, 600_000);
    }

    private static MarketItemsResponse oneItem(long id, long price) {
        return new MarketItemsResponse(1, 10, 1, List.of(new MarketItem(id, "item" + id, price, null)));
    }
}
