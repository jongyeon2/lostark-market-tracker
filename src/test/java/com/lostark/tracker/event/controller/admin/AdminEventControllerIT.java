package com.lostark.tracker.event.controller.admin;

import com.lostark.tracker.common.web.error.ApiErrorResponse;
import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.dto.AutoRegistrationResponse;
import com.lostark.tracker.event.dto.GameEventRequest;
import com.lostark.tracker.event.dto.GameEventResponse;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.repository.TrackedItemRepository;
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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testcontainers(Postgres + Redis)에서 이벤트 관리자 CRUD 전체 경우를 검증한다(ADMIN-01 / Phase Success Criterion
 * 2): 생성 201과 엔티티가 찍은 created_at/updated_at(D-07), 목록 GET은 occurred_at 내림차순, PUT은 occurred_at
 * 변경을 포함한 전체 교체와 updated_at 전진(D-06), DELETE 204, 없는 id에 대한 PUT/DELETE 404, @Valid 위반 400.
 * 404/400 본문은 모두 {timestamp,status,error,message} 계약으로 확인한다(D-09, D-10). 모든 관리자 호출이
 * X-Admin-Secret을 보내므로 04-02에서 게이트가 추가돼도 이 테스트는 바뀌지 않는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class AdminEventControllerIT extends PostgresRedisContainers {

    // KST 자정 경계(2026-01-01T15:00Z == 2026-01-02 00:00 KST)로 9시간 오차 버그를 막는다.
    private static final OffsetDateTime JAN = OffsetDateTime.of(2026, 1, 1, 15, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime FEB = OffsetDateTime.of(2026, 2, 1, 15, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime MAR = OffsetDateTime.of(2026, 3, 1, 15, 0, 0, 0, ZoneOffset.UTC);

    @Autowired
    TestRestTemplate rest;
    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    StringRedisTemplate redis;

    @Value("${admin.api.secret:test-admin-secret}")
    String adminSecret;

    @BeforeEach
    void clean() {
        // 자식(FK)을 먼저 지우고 부모를 지운다. @Transactional이 아니다(RANDOM_PORT 서버 스레드).
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
        gameEventRepository.deleteAll();
    }

    @Test
    void createReturns201AndEntityStampsTimestamps() {
        GameEventRequest request = new GameEventRequest(EventType.MAJOR_UPDATE, "여름 업데이트", JAN, "시즌 패치");

        ResponseEntity<GameEventResponse> created = rest.exchange(
                "/api/admin/events", HttpMethod.POST, AdminAuth.entity(request, adminSecret), GameEventResponse.class);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).isNotNull();
        assertThat(created.getBody().id()).isNotNull();
        assertThat(created.getBody().occurredAt().toInstant()).isEqualTo(JAN.toInstant());

        // DB 행의 created_at과 updated_at은 모두 엔티티가 찍은 값이며(D-07), 컨트롤러가 설정하지 않는다.
        GameEvent persisted = gameEventRepository.findById(created.getBody().id()).orElseThrow();
        assertThat(persisted.getCreatedAt()).isNotNull();
        assertThat(persisted.getUpdatedAt()).isNotNull();
        assertThat(persisted.getEventType()).isEqualTo(EventType.MAJOR_UPDATE);
    }

    @Test
    void createNewClassEventPersistsAdditiveEnumValue() {
        // v1.5(EVT-01): 추가된 이벤트 유형(NEW_CLASS/NEW_RAID/GENERAL_PATCH)가 바인딩·영속을 왕복한다.
        // 차원술사 출시발 각인서 시세 변동을 NEW_CLASS로 상관 기록하는 시나리오.
        GameEventRequest request = new GameEventRequest(EventType.NEW_CLASS, "차원술사 출시", JAN, "신규 직업");

        ResponseEntity<GameEventResponse> created = rest.exchange(
                "/api/admin/events", HttpMethod.POST, AdminAuth.entity(request, adminSecret), GameEventResponse.class);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).isNotNull();
        assertThat(created.getBody().eventType()).isEqualTo(EventType.NEW_CLASS);

        GameEvent persisted = gameEventRepository.findById(created.getBody().id()).orElseThrow();
        assertThat(persisted.getEventType()).isEqualTo(EventType.NEW_CLASS);
    }

    @Test
    void listReturnsEventsOrderedByOccurredAtDesc() {
        create(new GameEventRequest(EventType.LOA_ON, "1월", JAN, null));
        create(new GameEventRequest(EventType.SEASON_END, "3월", MAR, null));
        create(new GameEventRequest(EventType.BALANCE_PATCH, "2월", FEB, null));

        ResponseEntity<GameEventResponse[]> listed = rest.exchange(
                "/api/admin/events", HttpMethod.GET, AdminAuth.entity(adminSecret), GameEventResponse[].class);

        assertThat(listed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listed.getBody()).isNotNull();
        assertThat(listed.getBody())
                .extracting(GameEventResponse::occurredAt)
                .containsExactly(MAR, FEB, JAN);
    }

    @Test
    void autoRegisteredEventKeepsItsNoticeAfterEditing() {
        String notice = "https://lostark.game.onstove.com/News/Notice/Views/13645";
        Long id = gameEventRepository.save(GameEvent.fromNotice(EventType.GENERAL_PATCH, "일반 패치", JAN, notice)).getId();
        assertThat(create(new GameEventRequest(EventType.LOA_ON, "직접 등록", FEB, null)).sourceUrl()).isNull();

        GameEventResponse edited = rest.exchange("/api/admin/events/" + id, HttpMethod.PUT,
                AdminAuth.entity(new GameEventRequest(EventType.NEW_RAID, "신규 레이드", JAN, null), adminSecret),
                GameEventResponse.class).getBody();

        assertThat(edited).isNotNull();
        assertThat(edited.eventType()).isEqualTo(EventType.NEW_RAID);
        assertThat(edited.sourceUrl()).isEqualTo(notice);
    }

    @Test
    void autoRegistrationTellsWhenTheNoticesWereLastRead() {
        redis.delete("event:notice-checked-at");
        assertThat(autoRegistration().lastCheckedAt()).isNull();

        redis.opsForValue().set("event:notice-checked-at", "2026-12-31T01:05:00Z");
        assertThat(autoRegistration().lastCheckedAt()).isEqualTo(Instant.parse("2026-12-31T01:05:00Z"));
    }

    private AutoRegistrationResponse autoRegistration() {
        return rest.exchange("/api/admin/events/auto-registration", HttpMethod.GET, AdminAuth.entity(adminSecret),
                AutoRegistrationResponse.class).getBody();
    }

    @Test
    void putFullReplaceChangesOccurredAtAndAdvancesUpdatedAt() {
        Long id = create(new GameEventRequest(EventType.LOA_ON, "원래 제목", JAN, "원래")).id();
        OffsetDateTime createdAt = gameEventRepository.findById(id).orElseThrow().getCreatedAt();

        GameEventRequest replacement = new GameEventRequest(EventType.SEASON_END, "정정된 제목", MAR, "정정");
        ResponseEntity<GameEventResponse> replaced = rest.exchange(
                "/api/admin/events/" + id, HttpMethod.PUT, AdminAuth.entity(replacement, adminSecret),
                GameEventResponse.class);

        assertThat(replaced.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replaced.getBody()).isNotNull();
        // 전체 교체: occurred_at을 포함한 모든 필드가 덮어써진다(D-06).
        assertThat(replaced.getBody().eventType()).isEqualTo(EventType.SEASON_END);
        assertThat(replaced.getBody().title()).isEqualTo("정정된 제목");
        assertThat(replaced.getBody().occurredAt().toInstant()).isEqualTo(MAR.toInstant());

        GameEvent persisted = gameEventRepository.findById(id).orElseThrow();
        assertThat(persisted.getOccurredAt().toInstant()).isEqualTo(MAR.toInstant());
        // updated_at은 @PreUpdate로 created_at보다 뒤로 가고(D-07), created_at은 그대로다.
        assertThat(persisted.getCreatedAt().toInstant()).isEqualTo(createdAt.toInstant());
        assertThat(persisted.getUpdatedAt()).isAfter(persisted.getCreatedAt());
    }

    @Test
    void deleteReturns204AndRemovesFromList() {
        Long id = create(new GameEventRequest(EventType.LOA_ON, "삭제 대상", JAN, null)).id();

        ResponseEntity<Void> deleted = rest.exchange(
                "/api/admin/events/" + id, HttpMethod.DELETE, AdminAuth.entity(adminSecret), Void.class);

        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(deleted.getBody()).isNull();
        assertThat(gameEventRepository.findById(id)).isEmpty();
    }

    @Test
    void putOnMissingIdReturns404Contract() {
        GameEventRequest request = new GameEventRequest(EventType.LOA_ON, "없는 이벤트", JAN, null);

        ResponseEntity<ApiErrorResponse> resp = rest.exchange(
                "/api/admin/events/999999", HttpMethod.PUT, AdminAuth.entity(request, adminSecret),
                ApiErrorResponse.class);

        assertContract(resp, HttpStatus.NOT_FOUND);
    }

    @Test
    void deleteOnMissingIdReturns404Contract() {
        ResponseEntity<ApiErrorResponse> resp = rest.exchange(
                "/api/admin/events/999999", HttpMethod.DELETE, AdminAuth.entity(adminSecret), ApiErrorResponse.class);

        assertContract(resp, HttpStatus.NOT_FOUND);
    }

    @Test
    void postWithBlankTitleReturns400Contract() {
        assertContract(post(new GameEventRequest(EventType.LOA_ON, "  ", JAN, null)), HttpStatus.BAD_REQUEST);
    }

    @Test
    void postWithNullEventTypeReturns400Contract() {
        assertContract(post(new GameEventRequest(null, "제목", JAN, null)), HttpStatus.BAD_REQUEST);
    }

    @Test
    void postWithNullOccurredAtReturns400Contract() {
        assertContract(post(new GameEventRequest(EventType.LOA_ON, "제목", null, null)), HttpStatus.BAD_REQUEST);
    }

    private GameEventResponse create(GameEventRequest request) {
        ResponseEntity<GameEventResponse> resp = rest.exchange(
                "/api/admin/events", HttpMethod.POST, AdminAuth.entity(request, adminSecret), GameEventResponse.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return resp.getBody();
    }

    private ResponseEntity<ApiErrorResponse> post(GameEventRequest request) {
        return rest.exchange(
                "/api/admin/events", HttpMethod.POST, AdminAuth.entity(request, adminSecret), ApiErrorResponse.class);
    }

    private static void assertContract(ResponseEntity<ApiErrorResponse> resp, HttpStatus expected) {
        assertThat(resp.getStatusCode()).isEqualTo(expected);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().status()).isEqualTo(expected.value());
        assertThat(resp.getBody().error()).isEqualTo(expected.getReasonPhrase());
        assertThat(resp.getBody().timestamp()).isNotNull();
        assertThat(resp.getBody().message()).isNotBlank();
    }
}