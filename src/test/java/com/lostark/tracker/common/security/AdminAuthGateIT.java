package com.lostark.tracker.common.security;

import com.lostark.tracker.common.web.error.ApiErrorResponse;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.dto.TrackedItemRequest;
import com.lostark.tracker.item.dto.TrackedItemResponse;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.AdminAuth;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 4 Success Criterion 1 / ADMIN-03을 Testcontainers에서 처음부터 끝까지 증명한다. {@code /api/admin/**}는
 * 비밀값이 없거나 틀리면 {@code {timestamp,status,error,message}} 계약의 401(403이 아님을 명시적으로 확인),
 * 올바르면 201이다. 공개 조회(GET {@code /api/items}, {@code /api/health/collection})는 비밀값 없이도 계속
 * 200이다(Spring Security 추가로 인한 회귀 없음). 04-01의 {@link AdminAuth}를 재사용한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AdminAuthGateIT extends PostgresRedisContainers {

    @Autowired
    TestRestTemplate rest;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    GameEventRepository gameEventRepository;

    @Value("${admin.api.secret}")
    String adminSecret;

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
        gameEventRepository.deleteAll();
    }

    @Test
    void adminPostWithoutSecretReturns401Contract() {
        ResponseEntity<ApiErrorResponse> resp = rest.exchange(
                "/api/admin/items", HttpMethod.POST,
                new HttpEntity<>(new TrackedItemRequest("auth-1", "Gate item", "50010")),
                ApiErrorResponse.class);

        assertUnauthorizedContract(resp);
        assertThat(trackedItemRepository.findByExternalItemId("auth-1")).isEmpty();
    }

    @Test
    void adminPostWithWrongSecretReturns401Contract() {
        ResponseEntity<ApiErrorResponse> resp = rest.exchange(
                "/api/admin/items", HttpMethod.POST,
                AdminAuth.entity(new TrackedItemRequest("auth-2", "Gate item", "50010"), "wrong-secret"),
                ApiErrorResponse.class);

        assertUnauthorizedContract(resp);
        assertThat(trackedItemRepository.findByExternalItemId("auth-2")).isEmpty();
    }

    @Test
    void adminPostWithCorrectSecretReturns201() {
        ResponseEntity<TrackedItemResponse> resp = rest.exchange(
                "/api/admin/items", HttpMethod.POST,
                AdminAuth.entity(new TrackedItemRequest("auth-3", "Gate item", "50010"), adminSecret),
                TrackedItemResponse.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().id()).isNotNull();
        assertThat(resp.getBody().externalItemId()).isEqualTo("auth-3");
    }

    @Test
    void publicItemListStays200WithoutSecret() {
        ResponseEntity<TrackedItemResponse[]> resp =
                rest.getForEntity("/api/items", TrackedItemResponse[].class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void publicCollectionHealthStays200WithoutSecret() {
        ResponseEntity<String> resp = rest.getForEntity("/api/health/collection", String.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private static void assertUnauthorizedContract(ResponseEntity<ApiErrorResponse> resp) {
        // 반드시 401이며 절대 403이 아니다(D-02).
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(resp.getStatusCode()).isNotEqualTo(HttpStatus.FORBIDDEN);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().status()).isEqualTo(401);
        assertThat(resp.getBody().error()).isEqualTo("Unauthorized");
        assertThat(resp.getBody().timestamp()).isNotNull();
        assertThat(resp.getBody().message()).isNotBlank();
        // 오류 본문에 비밀값이 절대 되돌아오면 안 된다.
        assertThat(resp.getBody().message().toLowerCase()).doesNotContain("secret-");
    }
}