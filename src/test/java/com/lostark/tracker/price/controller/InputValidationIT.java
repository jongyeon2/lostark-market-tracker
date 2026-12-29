package com.lostark.tracker.price.controller;

import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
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

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code /prices} 입력 검증 계약을 처음부터 끝까지 증명한다(API-05, Success Criterion 5, D-13): {@code from>to} ->
 * 400, {@code window<=0}(to==from) -> 400, 품목 없음 -> 404, 형식이 잘못된 날짜 -> 400, 유효하지만 비어 있는 범위
 * -> 빈 배열을 담은 200. 400과 404 본문은 모두 직접 정의한 {@code {timestamp,status,error,message}} 형태다(D-10).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class InputValidationIT extends PostgresRedisContainers {

    @Autowired
    TestRestTemplate rest;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;

    private static final OffsetDateTime FROM = OffsetDateTime.parse("2026-06-21T15:00:00Z");
    private static final OffsetDateTime TO = OffsetDateTime.parse("2026-06-21T18:00:00Z");

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        gameEventRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    @Test
    void fromAfterToReturns400WithErrorContract() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));

        ResponseEntity<String> resp = getRaw(item.getId(), TO, FROM); // from > to인 경우

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody()).contains("\"status\":400");
        assertThat(resp.getBody()).contains("\"error\":\"Bad Request\"");
        assertThat(resp.getBody()).contains("\"timestamp\"");
        assertThat(resp.getBody()).contains("\"message\"");
    }

    @Test
    void zeroWindowReturns400() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));

        ResponseEntity<String> resp = getRaw(item.getId(), FROM, FROM); // to == from -> window <= 0

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody()).contains("\"status\":400");
    }

    @Test
    void missingItemReturns404() {
        ResponseEntity<String> resp = getRaw(999999L, FROM, TO); // 범위는 유효하지만 그런 품목이 없음

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resp.getBody()).contains("\"status\":404");
        assertThat(resp.getBody()).contains("\"error\":\"Not Found\"");
    }

    @Test
    void malformedDateReturns400NotServerError() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));

        ResponseEntity<String> resp = rest.getForEntity(
                "/api/items/{id}/prices?from={from}&to={to}", String.class,
                item.getId(), "not-a-date", TO.toString());

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody()).contains("\"status\":400");
    }

    @Test
    void validButEmptyRangeReturns200WithEmptyArrays() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("1001", "itemA", "50010"));
        // 품목이 있고 범위도 유효하지만 스냅샷/이벤트가 없음 -> 빈 200(404가 아님, D-13).

        ResponseEntity<TimelineResponse> resp = rest.getForEntity(
                "/api/items/{id}/prices?from={from}&to={to}", TimelineResponse.class,
                item.getId(), FROM.toString(), TO.toString());

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().downsampled()).isFalse();
        assertThat(resp.getBody().snapshots()).isEmpty();
        assertThat(resp.getBody().events()).isEmpty();
    }

    private ResponseEntity<String> getRaw(long itemId, OffsetDateTime from, OffsetDateTime to) {
        return rest.getForEntity(
                "/api/items/{id}/prices?from={from}&to={to}", String.class,
                itemId, from.toString(), to.toString());
    }
}
