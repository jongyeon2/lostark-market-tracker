package com.lostark.tracker.collection.controller;

import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.dto.CollectionHealthResponse;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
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

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code GET /api/health/collection}(OPS-01, Success Criterion 5, D-12)을 Testcontainers에서 증명한다. 스냅샷은
 * 가장 최근 {@code collection_run}(시각, 건수, 상태, 마커)을 반영하고, 보안상 가장 중요한 규칙으로 원본 JSON 본문에
 * 키/Authorization/비밀값이 새지 않는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class CollectionHealthIT extends PostgresRedisContainers {

    @Autowired
    TestRestTemplate rest;
    @Autowired
    CollectionRunRepository collectionRunRepository;

    @BeforeEach
    void clean() {
        collectionRunRepository.deleteAll();
    }

    @Test
    void healthReflectsLatestRunAndLeaksNoSecret() {
        // 더 오래된 실행.
        CollectionRun older = new CollectionRun(
                OffsetDateTime.parse("2026-06-21T15:00:00Z"), OffsetDateTime.parse("2026-06-21T15:01:00Z"),
                3, 3, 0, "SUCCESS");
        collectionRunRepository.save(older);
        // 더 최근 실행(started_at 기준 최신). RATE_LIMITED 마커가 있는 부분 성공이다.
        CollectionRun newer = new CollectionRun(
                OffsetDateTime.parse("2026-06-21T15:10:00Z"), null, 3, 2, 1, "RUNNING");
        newer.finish(OffsetDateTime.parse("2026-06-21T15:11:30Z"), 2, 1, "PARTIAL_SUCCESS");
        newer.setSummaryMessage("RATE_LIMITED");
        collectionRunRepository.save(newer);

        ResponseEntity<CollectionHealthResponse> resp =
                rest.getForEntity("/api/health/collection", CollectionHealthResponse.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        CollectionHealthResponse body = resp.getBody();
        assertThat(body).isNotNull();
        assertThat(body.lastRunAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-06-21T15:11:30Z").toInstant());
        assertThat(body.startedAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-06-21T15:10:00Z").toInstant());
        assertThat(body.itemsAttempted()).isEqualTo(3);
        assertThat(body.itemsSucceeded()).isEqualTo(2);
        assertThat(body.itemsFailed()).isEqualTo(1);
        assertThat(body.status()).isEqualTo("PARTIAL_SUCCESS");
        assertThat(body.summaryMessage()).isEqualTo("RATE_LIMITED");

        // 비밀값 금지 가드(D-12): 원본 본문에 key/Authorization/bearer/token이 없다.
        String raw = rest.getForObject("/api/health/collection", String.class).toLowerCase();
        assertThat(raw).doesNotContain("key");
        assertThat(raw).doesNotContain("authorization");
        assertThat(raw).doesNotContain("bearer");
        assertThat(raw).doesNotContain("token");
    }

    @Test
    void noRunsReturns200WithNoRunsStatus() {
        ResponseEntity<CollectionHealthResponse> resp =
                rest.getForEntity("/api/health/collection", CollectionHealthResponse.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().status()).isEqualTo("NO_RUNS");
        assertThat(resp.getBody().lastRunAt()).isNull();
        assertThat(resp.getBody().itemsAttempted()).isZero();
    }
}
