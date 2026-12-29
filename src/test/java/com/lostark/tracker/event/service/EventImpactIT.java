package com.lostark.tracker.event.service;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.dto.EventImpactResponse;
import com.lostark.tracker.event.dto.GameEventRequest;
import com.lostark.tracker.event.dto.GameEventResponse;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.AdminAuth;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * 이벤트 영향 v1 지표(IMPACT-01, D-01/D-06/D-07/D-08/D-09)를 Testcontainers에서 처음부터 끝까지 증명한다:
 * {@code min_price}로 구한 §79 기준점 단일 스냅샷 변동률 {@code change_rate = post/pre - 1}, occurred_at 내림차순
 * 정렬, 이벤트가 없을 때의 200, 품목이 없을 때의 404, window 파라미터 400의 모든 경우, N+1 일괄 조회 가드(이벤트가
 * N>=2개여도 스냅샷 조회는 정확히 한 번), 관리자 쓰기 -> 상관 조회로 이어지는 E2E 흐름. 정상 경로의 기준점은
 * 이벤트에서 30분 이내에 두어, 05-02의 신선도 게이트가 생겨도 고칠 필요가 없다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class EventImpactIT extends PostgresRedisContainers {

    // 2026-06-22 00:00 KST == 2026-06-21T15:00:00Z (9시간 오차 경계 가드).
    private static final OffsetDateTime E = OffsetDateTime.parse("2026-06-21T15:00:00Z");

    @Autowired
    TestRestTemplate rest;
    @MockitoSpyBean
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;

    @Value("${admin.api.secret:test-admin-secret}")
    String adminSecret;

    @BeforeEach
    void clean() {
        // FK 순서: 자식 스냅샷 먼저, 그다음 품목, 그다음 이벤트(이벤트에는 FK가 없지만 셋 다 지운다).
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
        gameEventRepository.deleteAll();
    }

    @Test
    void happyPathComputesAnchorDeltaChangeRate() {
        TrackedItem item = saveItem();
        saveEvent(EventType.MAJOR_UPDATE, "여름 업데이트", E);
        saveSnap(item, E.minusMinutes(10), 1000L); // pre 기준점(30분 이내 -> 05-02 이후에도 ok 유지)
        saveSnap(item, E.plusMinutes(10), 1200L);  // post 기준점

        ResponseEntity<EventImpactResponse> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window={w}", EventImpactResponse.class, item.getId(), 24);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().itemId()).isEqualTo(item.getId());
        assertThat(resp.getBody().window()).isEqualTo(24);
        assertThat(resp.getBody().events()).hasSize(1);

        var event = resp.getBody().events().get(0);
        assertThat(event.status()).isEqualTo("ok");
        assertThat(event.eventType()).isEqualTo(EventType.MAJOR_UPDATE);
        assertThat(event.prePrice()).isEqualTo(1000L);
        assertThat(event.postPrice()).isEqualTo(1200L);
        assertThat(event.preAnchorAt().toInstant()).isEqualTo(E.minusMinutes(10).toInstant());
        assertThat(event.postAnchorAt().toInstant()).isEqualTo(E.plusMinutes(10).toInstant());
        // 1200 / 1000 - 1 = 0.2 (시간적 상관이며 원인이라는 주장이 아니다).
        assertThat(event.changeRate()).isEqualByComparingTo("0.2");
    }

    @Test
    void eventsAreReturnedNewestFirst() {
        TrackedItem item = saveItem();
        saveEvent(EventType.LOA_ON, "older", E);
        saveEvent(EventType.SEASON_END, "newer", E.plusHours(48));

        ResponseEntity<EventImpactResponse> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window={w}", EventImpactResponse.class, item.getId(), 24);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().events())
                .extracting(i -> i.occurredAt().toInstant())
                .containsExactly(E.plusHours(48).toInstant(), E.toInstant());
    }

    @Test
    void existingItemWithNoEventsReturns200EmptyArray() {
        TrackedItem item = saveItem();

        ResponseEntity<EventImpactResponse> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window={w}", EventImpactResponse.class, item.getId(), 24);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().events()).isEmpty();
    }

    @Test
    void missingItemReturns404Contract() {
        ResponseEntity<String> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window={w}", String.class, 999999L, 24);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resp.getBody()).contains("\"status\":404");
        assertThat(resp.getBody()).contains("\"error\":\"Not Found\"");
    }

    @Test
    void zeroWindowReturns400() {
        long id = saveItem().getId();
        assertThat(getRaw(id, "0").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(getRaw(id, "0").getBody()).contains("\"status\":400");
    }

    @Test
    void negativeWindowReturns400() {
        long id = saveItem().getId();
        assertThat(getRaw(id, "-1").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(getRaw(id, "-1").getBody()).contains("\"status\":400");
    }

    @Test
    void windowAboveCapReturns400() {
        long id = saveItem().getId();
        assertThat(getRaw(id, "200").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(getRaw(id, "200").getBody()).contains("\"status\":400");
    }

    @Test
    void omittedWindowReturns400() {
        long id = saveItem().getId();
        ResponseEntity<String> resp = rest.getForEntity(
                "/api/items/{id}/event-impact", String.class, id);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody()).contains("\"status\":400");
    }

    @Test
    void nonIntegerWindowReturns400() {
        long id = saveItem().getId();
        assertThat(getRaw(id, "abc").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(getRaw(id, "abc").getBody()).contains("\"status\":400");
    }

    @Test
    void snapshotRangeFinderIsCalledExactlyOnceForMultipleEvents() {
        TrackedItem item = saveItem();
        // 앞뒤로 각자의 스냅샷을 가진 이벤트 두 개. 일괄 조회 한 번으로 둘 다 다뤄야 한다.
        saveEvent(EventType.LOA_ON, "e1", E);
        saveSnap(item, E.minusMinutes(10), 1000L);
        saveSnap(item, E.plusMinutes(10), 1100L);
        saveEvent(EventType.SEASON_END, "e2", E.plusHours(48));
        saveSnap(item, E.plusHours(48).minusMinutes(10), 2000L);
        saveSnap(item, E.plusHours(48).plusMinutes(10), 2200L);

        rest.getForEntity("/api/items/{id}/event-impact?window={w}",
                EventImpactResponse.class, item.getId(), 24);

        // D-09 / 설계 T7: 이벤트 N개 -> 스냅샷 범위 조회 1회, 절대 2N회가 아니다.
        verify(priceSnapshotRepository, times(1))
                .findByTrackedItem_IdAndCollectedAtBetweenOrderByCollectedAtAsc(anyLong(), any(), any());
    }

    @Test
    void adminRegisteredEventSurfacesInEventImpact() {
        // E2E(엔지니어링 리뷰): 관리자가 인증된 쓰기 경로로 이벤트를 등록하고 그 앞뒤에 스냅샷이 있으면, 이벤트
        // 영향은 관리자가 넣은 occurred_at을 기준으로 계산한 change_rate를 반환한다.
        TrackedItem item = saveItem();
        GameEventRequest req = new GameEventRequest(EventType.BALANCE_PATCH, "밸런스 패치", E, "5.0 패치");
        ResponseEntity<GameEventResponse> created = rest.exchange(
                "/api/admin/events", HttpMethod.POST, AdminAuth.entity(req, adminSecret), GameEventResponse.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        saveSnap(item, E.minusMinutes(10), 500L);
        saveSnap(item, E.plusMinutes(10), 750L);

        ResponseEntity<EventImpactResponse> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window={w}", EventImpactResponse.class, item.getId(), 24);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().events()).hasSize(1);
        var event = resp.getBody().events().get(0);
        assertThat(event.status()).isEqualTo("ok");
        assertThat(event.title()).isEqualTo("밸런스 패치");
        // 750 / 500 - 1 = 0.5
        assertThat(event.changeRate()).isEqualByComparingTo("0.5");
    }

    private ResponseEntity<String> getRaw(long itemId, String window) {
        return rest.getForEntity(
                "/api/items/{id}/event-impact?window={w}", String.class, itemId, window);
    }

    // --- 필터 · 정렬 · limit (2026-07-20) -------------------------------------------------------
    // 이 엔드포인트는 등록된 이벤트를 전부 계산해 전부 반환했다. 만 건이면 응답이 3~4MB가 되고
    // 클라이언트가 그걸 다 그린다. 아래 테스트들이 고정하는 것은 "잘라 보내되 잘랐다고 말한다"이다.

    @Test
    void typesFilterSelectsOnlyThoseKinds() {
        TrackedItem item = saveItem();
        saveEvent(EventType.LOA_ON, "로아온", E);
        saveEvent(EventType.NEW_RAID, "신규 레이드", E.plusHours(1));
        saveEvent(EventType.BALANCE_PATCH, "밸패", E.plusHours(2));

        ResponseEntity<EventImpactResponse> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window=24&types=LOA_ON,BALANCE_PATCH",
                EventImpactResponse.class, item.getId());

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().events())
                .extracting(i -> i.eventType())
                .containsExactlyInAnyOrder(EventType.BALANCE_PATCH, EventType.LOA_ON);
        // totalCount는 필터 적용 후 건수 — 전체 3건이 아니다.
        assertThat(resp.getBody().totalCount()).isEqualTo(2);
    }

    @Test
    void sortAscReturnsOldestFirst() {
        TrackedItem item = saveItem();
        saveEvent(EventType.LOA_ON, "older", E);
        saveEvent(EventType.SEASON_END, "newer", E.plusHours(48));

        ResponseEntity<EventImpactResponse> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window=24&sort=occurred_asc",
                EventImpactResponse.class, item.getId());

        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().events())
                .extracting(i -> i.occurredAt().toInstant())
                .containsExactly(E.toInstant(), E.plusHours(48).toInstant());
    }

    /**
     * 가장 중요한 테스트: {@code limit}은 목록을 자르지만 {@code totalCount}는 여전히 일치한 건수를 알려 준다. 이
     * 구분이 없으면 잘린 화면과 전체 화면을 구별할 수 없고, 클라이언트는 더 보기로 가져올 것이 남았는지 알 수 없다.
     */
    @Test
    void limitCutsTheListButTotalCountStillReportsEveryMatch() {
        TrackedItem item = saveItem();
        for (int i = 0; i < 5; i++) {
            saveEvent(EventType.GENERAL_PATCH, "patch" + i, E.plusHours(i));
        }

        ResponseEntity<EventImpactResponse> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window=24&limit=2",
                EventImpactResponse.class, item.getId());

        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().events()).hasSize(2);
        assertThat(resp.getBody().totalCount()).isEqualTo(5);
        // 최신순 기본값이므로 잘려 나온 2건은 가장 최근 2건이어야 한다.
        assertThat(resp.getBody().events())
                .extracting(i -> i.occurredAt().toInstant())
                .containsExactly(E.plusHours(4).toInstant(), E.plusHours(3).toInstant());
    }

    /** 파라미터를 안 주면 전체 타입 · 최신순 · 기본 상한. 기존 호출자의 계약이 유지된다. */
    @Test
    void defaultsAreAllTypesNewestFirst() {
        TrackedItem item = saveItem();
        saveEvent(EventType.LOA_ON, "older", E);
        saveEvent(EventType.NEW_CLASS, "newer", E.plusHours(10));

        ResponseEntity<EventImpactResponse> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window=24", EventImpactResponse.class, item.getId());

        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().totalCount()).isEqualTo(2);
        assertThat(resp.getBody().events())
                .extracting(i -> i.occurredAt().toInstant())
                .containsExactly(E.plusHours(10).toInstant(), E.toInstant());
    }

    /*
      화이트리스트는 방어가 아니라 load-bearing이다. 모르는 sort를 기본값으로 흘려보내면 화면은
      "오래된순"이라고 말하는데 목록은 최신순 그대로다 — MarketSearchService가 정렬 vocabulary에
      세운 규율과 같다. 잘못된 타입도 조용히 버리면 "그 종류엔 데이터가 없다"로 읽힌다.
    */
    @Test
    void unknownSortIs400() {
        TrackedItem item = saveItem();
        ResponseEntity<String> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window=24&sort=title_desc", String.class, item.getId());
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void unknownEventTypeIs400() {
        TrackedItem item = saveItem();
        ResponseEntity<String> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window=24&types=LOA_ON,NOT_A_TYPE", String.class, item.getId());
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void limitOutOfBoundsIs400() {
        TrackedItem item = saveItem();
        assertThat(rest.getForEntity("/api/items/{id}/event-impact?window=24&limit=0",
                String.class, item.getId()).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(rest.getForEntity("/api/items/{id}/event-impact?window=24&limit=201",
                String.class, item.getId()).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    /** 400은 404보다 먼저 (D-08/D-13) — 새 파라미터도 같은 자리에서 검증되는지 고정한다. */
    @Test
    void badParamOnMissingItemIs400Not404() {
        ResponseEntity<String> resp = rest.getForEntity(
                "/api/items/{id}/event-impact?window=24&sort=nope", String.class, 999999L);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private TrackedItem saveItem() {
        return trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
    }

    private void saveEvent(EventType type, String title, OffsetDateTime occurredAt) {
        gameEventRepository.save(new GameEvent(type, title, occurredAt, null));
    }

    private void saveSnap(TrackedItem item, OffsetDateTime collectedAt, Long minPrice) {
        priceSnapshotRepository.save(new PriceSnapshot(item, collectedAt, minPrice, collectedAt));
    }
}
