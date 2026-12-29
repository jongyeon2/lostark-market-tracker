package com.lostark.tracker.coupon.controller.admin;

import com.lostark.tracker.common.web.error.ApiErrorResponse;
import com.lostark.tracker.coupon.domain.Coupon;
import com.lostark.tracker.coupon.dto.CouponRequest;
import com.lostark.tracker.coupon.dto.CouponResponse;
import com.lostark.tracker.coupon.repository.CouponRepository;
import com.lostark.tracker.support.AdminAuth;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testcontainers(Postgres + Redis)에서 쿠폰 관리자 CRUD 전체 경우를 검증한다(COUPON-01).
 * {@link com.lostark.tracker.event.controller.admin.AdminEventControllerIT}와 같은 구성이다: 생성 201과 엔티티가
 * 찍은 created_at/updated_at, 목록 GET은 expires_at 오름차순(만료 포함), PUT은 code/reward/expiresAt 전체 교체와
 * updated_at 전진, DELETE 204, 없는 id에 대한 PUT/DELETE 404, @Valid 위반 400. 404/400 본문은 모두
 * {timestamp,status,error,message} 계약으로 확인한다. 인증 게이트 사례도 추가한다. X-Admin-Secret 없는 POST는 401
 * 계약을 반환한다(SPEC: 비밀값 없는 요청은 401). 이 401 사례를 뺀 나머지 호출은 모두
 * X-Admin-Secret을 보낸다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class AdminCouponControllerIT extends PostgresRedisContainers {

    private static final LocalDate JAN = LocalDate.of(2026, 1, 1);
    private static final LocalDate FEB = LocalDate.of(2026, 2, 1);
    private static final LocalDate MAR = LocalDate.of(2026, 3, 1);

    @Autowired
    TestRestTemplate rest;
    @Autowired
    CouponRepository couponRepository;

    @Value("${admin.api.secret:test-admin-secret}")
    String adminSecret;

    @BeforeEach
    void clean() {
        couponRepository.deleteAll();
    }

    @Test
    void createReturns201AndEntityStampsTimestamps() {
        CouponRequest request = new CouponRequest("SUMMER2026", "골드 10000", null, JAN);

        ResponseEntity<CouponResponse> created = rest.exchange(
                "/api/admin/coupons", HttpMethod.POST, AdminAuth.entity(request, adminSecret), CouponResponse.class);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).isNotNull();
        assertThat(created.getBody().id()).isNotNull();
        assertThat(created.getBody().code()).isEqualTo("SUMMER2026");
        assertThat(created.getBody().expiresAt()).isEqualTo(JAN);

        // DB 행의 created_at과 updated_at은 모두 엔티티가 찍은 값이며, 컨트롤러가 설정하지 않는다.
        Coupon persisted = couponRepository.findById(created.getBody().id()).orElseThrow();
        assertThat(persisted.getCreatedAt()).isNotNull();
        assertThat(persisted.getUpdatedAt()).isNotNull();
        assertThat(persisted.getReward()).isEqualTo("골드 10000");
    }

    @Test
    void listReturnsCouponsOrderedByExpiresAtAsc() {
        create(new CouponRequest("C-JAN", "보상1", null, JAN));
        create(new CouponRequest("C-MAR", "보상3", null, MAR));
        create(new CouponRequest("C-FEB", "보상2", null, FEB));

        ResponseEntity<CouponResponse[]> listed = rest.exchange(
                "/api/admin/coupons", HttpMethod.GET, AdminAuth.entity(adminSecret), CouponResponse[].class);

        assertThat(listed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listed.getBody()).isNotNull();
        // 만료가 가까운 순(expires_at 오름차순). 관리자 목록에는 모든 쿠폰이 포함된다.
        assertThat(listed.getBody())
                .extracting(CouponResponse::expiresAt)
                .containsExactly(JAN, FEB, MAR);
    }

    @Test
    void putFullReplaceChangesAllFieldsAndAdvancesUpdatedAt() {
        Long id = create(new CouponRequest("OLD", "원래 보상", null, JAN)).id();
        OffsetDateTime createdAt = couponRepository.findById(id).orElseThrow().getCreatedAt();

        CouponRequest replacement = new CouponRequest("NEW", "정정 보상", null, MAR);
        ResponseEntity<CouponResponse> replaced = rest.exchange(
                "/api/admin/coupons/" + id, HttpMethod.PUT, AdminAuth.entity(replacement, adminSecret),
                CouponResponse.class);

        assertThat(replaced.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replaced.getBody()).isNotNull();
        // 전체 교체: code, reward, expiresAt이 모두 덮어써진다.
        assertThat(replaced.getBody().code()).isEqualTo("NEW");
        assertThat(replaced.getBody().reward()).isEqualTo("정정 보상");
        assertThat(replaced.getBody().expiresAt()).isEqualTo(MAR);

        Coupon persisted = couponRepository.findById(id).orElseThrow();
        assertThat(persisted.getExpiresAt()).isEqualTo(MAR);
        // updated_at은 @PreUpdate로 created_at보다 뒤로 가고, created_at은 그대로다.
        assertThat(persisted.getCreatedAt().toInstant()).isEqualTo(createdAt.toInstant());
        assertThat(persisted.getUpdatedAt()).isAfter(persisted.getCreatedAt());
    }

    @Test
    void deleteReturns204AndRemovesFromList() {
        Long id = create(new CouponRequest("DEL", "삭제 대상", null, JAN)).id();

        ResponseEntity<Void> deleted = rest.exchange(
                "/api/admin/coupons/" + id, HttpMethod.DELETE, AdminAuth.entity(adminSecret), Void.class);

        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(deleted.getBody()).isNull();
        assertThat(couponRepository.findById(id)).isEmpty();
    }

    @Test
    void putOnMissingIdReturns404Contract() {
        CouponRequest request = new CouponRequest("NOPE", "없음", null, JAN);

        ResponseEntity<ApiErrorResponse> resp = rest.exchange(
                "/api/admin/coupons/999999", HttpMethod.PUT, AdminAuth.entity(request, adminSecret),
                ApiErrorResponse.class);

        assertContract(resp, HttpStatus.NOT_FOUND);
    }

    @Test
    void deleteOnMissingIdReturns404Contract() {
        ResponseEntity<ApiErrorResponse> resp = rest.exchange(
                "/api/admin/coupons/999999", HttpMethod.DELETE, AdminAuth.entity(adminSecret), ApiErrorResponse.class);

        assertContract(resp, HttpStatus.NOT_FOUND);
    }

    @Test
    void postWithBlankCodeReturns400Contract() {
        assertContract(post(new CouponRequest("  ", "보상", null, JAN)), HttpStatus.BAD_REQUEST);
    }

    @Test
    void postWithNullExpiresAtReturns400Contract() {
        assertContract(post(new CouponRequest("CODE", "보상", null, null)), HttpStatus.BAD_REQUEST);
    }

    /* ── 시작일 (V8) ───────────────────────────────────────────────────────────────────────── */

    @Test
    void createRoundTripsStartsAt() {
        CouponResponse created = create(new CouponRequest("PERIOD", "보상", JAN, MAR));

        assertThat(created.startsAt()).isEqualTo(JAN);
        assertThat(created.expiresAt()).isEqualTo(MAR);
        assertThat(couponRepository.findById(created.id()).orElseThrow().getStartsAt()).isEqualTo(JAN);
    }

    @Test
    void startsAtIsOptional() {
        // 시작일을 모르는 쿠폰은 없는 날짜를 지어내지 않고 그대로 등록된다 — 화면은 "~ 만료일"로 렌더한다.
        CouponResponse created = create(new CouponRequest("NO-START", "보상", null, JAN));

        assertThat(created.startsAt()).isNull();
        assertThat(created.expiresAt()).isEqualTo(JAN);
    }

    @Test
    void postWithStartsAtAfterExpiresAtReturns400Contract() {
        assertContract(post(new CouponRequest("REVERSED", "보상", MAR, JAN)), HttpStatus.BAD_REQUEST);
    }

    @Test
    void startsAtEqualToExpiresAtIsAccepted() {
        // 하루짜리 쿠폰 — 경계는 유효하다.
        assertThat(create(new CouponRequest("ONE-DAY", "보상", JAN, JAN)).startsAt()).isEqualTo(JAN);
    }

    @Test
    void replaceCanClearStartsAt() {
        // PUT은 full-replace다 — startsAt 생략은 "그대로 두기"가 아니라 "지우기"를 뜻한다.
        Long id = create(new CouponRequest("HAS-START", "보상", JAN, MAR)).id();

        ResponseEntity<CouponResponse> replaced = rest.exchange(
                "/api/admin/coupons/" + id, HttpMethod.PUT,
                AdminAuth.entity(new CouponRequest("HAS-START", "보상", null, MAR), adminSecret),
                CouponResponse.class);

        assertThat(replaced.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replaced.getBody()).isNotNull();
        assertThat(replaced.getBody().startsAt()).isNull();
    }

    @Test
    void postWithoutSecretReturns401Contract() {
        // X-Admin-Secret 헤더가 아예 없다. /api/admin/** 게이트가 401 계약으로 거부해야 한다.
        ResponseEntity<ApiErrorResponse> resp = rest.exchange(
                "/api/admin/coupons", HttpMethod.POST,
                new HttpEntity<>(new CouponRequest("NOSECRET", "보상", null, JAN)),
                ApiErrorResponse.class);

        // 반드시 401이며 절대 403이 아니다.
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(resp.getStatusCode()).isNotEqualTo(HttpStatus.FORBIDDEN);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().status()).isEqualTo(401);
        assertThat(resp.getBody().error()).isEqualTo("Unauthorized");
        assertThat(resp.getBody().timestamp()).isNotNull();
        assertThat(resp.getBody().message()).isNotBlank();
        // 거부된 요청은 아무것도 저장하지 않았다.
        assertThat(couponRepository.findAll()).isEmpty();
    }

    private CouponResponse create(CouponRequest request) {
        ResponseEntity<CouponResponse> resp = rest.exchange(
                "/api/admin/coupons", HttpMethod.POST, AdminAuth.entity(request, adminSecret), CouponResponse.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return resp.getBody();
    }

    private ResponseEntity<ApiErrorResponse> post(CouponRequest request) {
        return rest.exchange(
                "/api/admin/coupons", HttpMethod.POST, AdminAuth.entity(request, adminSecret), ApiErrorResponse.class);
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
