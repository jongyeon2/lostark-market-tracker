package com.lostark.tracker.item.controller.admin;

import com.lostark.tracker.common.web.error.ApiErrorResponse;
import com.lostark.tracker.item.domain.TrackedItem;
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
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 관리자 품목 목록은 읽기 전용이다. 수집이 멈춘 품목까지 보여 주되, 등록과 삭제는 API로 할 수 없다(품목은 명단 파일로만
 * 바꾼다, architecture-v2.md D4).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class AdminItemControllerIT extends PostgresRedisContainers {

    @Autowired
    TestRestTemplate rest;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;

    @Value("${admin.api.secret}")
    String adminSecret;

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    @Test
    void listsStoppedItemsAfterActiveOnes() {
        TrackedItem stopped = new TrackedItem("66102201", "가 멈춘 품목", "50010");
        stopped.setActive(false);
        trackedItemRepository.save(stopped);
        trackedItemRepository.save(new TrackedItem("66102202", "다 활성 품목", "50010"));
        trackedItemRepository.save(new TrackedItem("66102203", "나 활성 품목", "50010"));

        ResponseEntity<TrackedItemResponse[]> resp = rest.exchange(
                "/api/admin/items", HttpMethod.GET, AdminAuth.entity(adminSecret), TrackedItemResponse[].class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody())
                .extracting(TrackedItemResponse::displayName, TrackedItemResponse::active)
                .containsExactly(tuple("나 활성 품목", true), tuple("다 활성 품목", true), tuple("가 멈춘 품목", false));
        // 공개 목록에는 멈춘 품목이 나오지 않는다.
        assertThat(rest.getForObject("/api/items", TrackedItemResponse[].class))
                .extracting(TrackedItemResponse::externalItemId)
                .containsExactlyInAnyOrder("66102202", "66102203");
    }

    @Test
    void rejectsListingWithoutSecret() {
        ResponseEntity<ApiErrorResponse> resp = rest.getForEntity("/api/admin/items", ApiErrorResponse.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().status()).isEqualTo(401);
        assertThat(resp.getBody().message()).isNotBlank();
    }

    @Test
    void itemsCannotBeAddedOrStoppedThroughTheApi() {
        Long id = trackedItemRepository.save(new TrackedItem("66102204", "활성 품목", "50010")).getId();

        ResponseEntity<String> post = rest.exchange("/api/admin/items", HttpMethod.POST,
                AdminAuth.entity(Map.of("externalItemId", "66102205", "displayName", "새 품목"), adminSecret),
                String.class);
        ResponseEntity<String> delete = rest.exchange("/api/admin/items/" + id, HttpMethod.DELETE,
                AdminAuth.entity(adminSecret), String.class);

        assertThat(post.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(delete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(trackedItemRepository.findAll())
                .extracting(TrackedItem::getExternalItemId, TrackedItem::isActive)
                .containsExactly(tuple("66102204", true));
    }
}
