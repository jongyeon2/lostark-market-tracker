package com.lostark.tracker.item.controller;

import com.lostark.tracker.event.dto.EnrichedEventImpactResponse;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.dto.TrackedItemResponse;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.dto.LatestPriceResponse;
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
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 조회 경로에 추가한 부가 정보 계층(ITEM-03)을 증명한다. 네 가지 조회 응답(품목 목록, 최신가, 타임라인, 이벤트
 * 영향)이 모두 {@code iconUrl}/{@code itemGroup}/{@code roleGroup}을 노출하고, 두 번째 {@code latest} 호출(캐시
 * 히트)도 같은 부가 정보를 반환한다(캐시 값에 함께 넣었으므로 API-02의 DB 조회 0회 특성이 유지된다). ITEM-04
 * 불변식(collect/cache/event-impact 소스 변경 0줄)은 계획의 {@code git diff} 게이트와 손대지 않은 기존 회귀
 * 테스트가 따로 보장한다.
 *
 * <p>{@code test} 프로필(CatalogReconciler 비활성)에서 실행되므로, 부가 정보가 있는 {@link TrackedItem} 픽스처를 직접
 * 넣고 HTTP로 엔드포인트를 호출한다. 키도 네트워크도 필요 없다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class ItemEnrichmentReadIT extends PostgresRedisContainers {

    private static final String EXTERNAL_ID = "6861009";
    private static final String ICON_URL =
            "https://cdn-lostark.game.onstove.com/efui_iconatlas/use/use_8_109.png";
    private static final String ITEM_GROUP = "강화재료";
    private static final String ROLE_GROUP = "MATERIAL";
    // 시드한 스냅샷의 KST 자정 UTC 경계 시각(9시간 오차 가드, D-11).
    private static final OffsetDateTime AT = OffsetDateTime.parse("2026-06-21T15:00:00Z");

    @Autowired
    TestRestTemplate rest;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    GameEventRepository gameEventRepository;

    private long itemId;

    @BeforeEach
    void seedEnrichedFixture() {
        // FK 순서: 자식 스냅샷 먼저, 그다음 품목, 그다음 이벤트.
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
        gameEventRepository.deleteAll();

        TrackedItem item = trackedItemRepository.save(new TrackedItem(
                EXTERNAL_ID, "상급 오레하 융화 재료", "50010", ICON_URL, ITEM_GROUP, ROLE_GROUP));
        itemId = item.getId();
        priceSnapshotRepository.save(new PriceSnapshot(item, AT, 1000L, AT));
    }

    @Test
    void itemListExposesEnrichment() {
        ResponseEntity<TrackedItemResponse[]> resp =
                rest.getForEntity("/api/items", TrackedItemResponse[].class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        TrackedItemResponse mine = Arrays.stream(resp.getBody())
                .filter(i -> EXTERNAL_ID.equals(i.externalItemId()))
                .findFirst().orElseThrow();
        assertThat(mine.iconUrl()).isEqualTo(ICON_URL);
        assertThat(mine.itemGroup()).isEqualTo(ITEM_GROUP);
        assertThat(mine.roleGroup()).isEqualTo(ROLE_GROUP);
    }

    @Test
    void latestExposesEnrichmentAndCacheHitPreservesIt() {
        ResponseEntity<LatestPriceResponse> first =
                rest.getForEntity("/api/items/{id}/latest", LatestPriceResponse.class, itemId);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(first.getBody()).isNotNull();
        assertThat(first.getBody().iconUrl()).isEqualTo(ICON_URL);
        assertThat(first.getBody().itemGroup()).isEqualTo(ITEM_GROUP);
        assertThat(first.getBody().roleGroup()).isEqualTo(ROLE_GROUP);

        // 두 번째 호출은 캐시 히트다. 부가 정보가 캐시 값에 들어 있으므로 추가 DB 조회 없이 같은 부가 정보를
        // 반환한다(API-02의 DB 조회 0회 유지).
        ResponseEntity<LatestPriceResponse> second =
                rest.getForEntity("/api/items/{id}/latest", LatestPriceResponse.class, itemId);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getBody()).isNotNull();
        assertThat(second.getBody().iconUrl()).isEqualTo(ICON_URL);
        assertThat(second.getBody().itemGroup()).isEqualTo(ITEM_GROUP);
        assertThat(second.getBody().roleGroup()).isEqualTo(ROLE_GROUP);
    }

    @Test
    void timelineExposesEnrichmentAtTopLevel() {
        ResponseEntity<TimelineResponse> resp = rest.getForEntity(
                "/api/items/{id}/prices?from={from}&to={to}", TimelineResponse.class,
                itemId, AT.minusHours(1).toString(), AT.plusHours(1).toString());

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().iconUrl()).isEqualTo(ICON_URL);
        assertThat(resp.getBody().itemGroup()).isEqualTo(ITEM_GROUP);
        assertThat(resp.getBody().roleGroup()).isEqualTo(ROLE_GROUP);
    }

    @Test
    void eventImpactExposesEnrichmentAtTopLevel() {
        ResponseEntity<EnrichedEventImpactResponse> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window={w}", EnrichedEventImpactResponse.class, itemId, 24);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().itemId()).isEqualTo(itemId);
        assertThat(resp.getBody().window()).isEqualTo(24);
        assertThat(resp.getBody().iconUrl()).isEqualTo(ICON_URL);
        assertThat(resp.getBody().itemGroup()).isEqualTo(ITEM_GROUP);
        assertThat(resp.getBody().roleGroup()).isEqualTo(ROLE_GROUP);
        // 시드한 스냅샷의 한국 날짜(UTC로는 6월 21일).
        assertThat(resp.getBody().firstDataDate()).isEqualTo(LocalDate.parse("2026-06-22"));
        // 시드한 이벤트 없음 -> (null이 아닌) 빈 events 배열을 담은 200(형태 유지).
        assertThat(resp.getBody().events()).isNotNull().isEmpty();
    }
}
