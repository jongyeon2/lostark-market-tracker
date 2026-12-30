package com.lostark.tracker.market.controller;

import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.market.dto.MarketSearchItem;
import com.lostark.tracker.market.dto.MarketSearchResponse;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * {@code GET /api/market/**} 조회 계약을 HTTP로 증명한다. {@link LostarkApiClient}는 mock이다(실제 호출·키 없음).
 * 클라이언트가 우회할 수 없는 서버 측 가드를 고정한다. 아바타 {@code class}는 필수이고 화이트리스트에 있는 부위만
 * 받으며, 둘 다 어기면 공통 오류 계약의 400이다. 500이나 조용히 틀린 카테고리는 절대 나오지 않는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class MarketControllerIT extends PostgresRedisContainers {

    @MockitoBean
    LostarkApiClient client;

    @Autowired
    TestRestTemplate rest;
    @Autowired
    RedisConnectionFactory redisConnectionFactory;

    @BeforeEach
    void reset() {
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            connection.serverCommands().flushAll();
        }
        when(client.searchMarket(anyString(), any(), any(), anyInt(), anyString(), anyString()))
                .thenReturn(new MarketSearchResponse(1, 10, 1, List.of(
                        new MarketSearchItem(1L, "x", "영웅", "https://cdn/x.png", 100L, 101L, 1.0, 2))));
    }

    /**
     * 모험의 서는 이제 카테고리 전체를 한 응답에 담는다(q/정렬/방향/페이지 없음). 대륙별 화면에는 모든 페이지에
     * 걸친 행이 필요하고, 필터와 정렬은 클라이언트가 직접 한다.
     * {@link com.lostark.tracker.market.service.MarketSearchService#getAdventureAll()} 참고.
     */
    @Test
    void adventureReturns200WithEveryItem() {
        ResponseEntity<MarketSearchResponse> res = rest.getForEntity(
                "/api/market/adventure", MarketSearchResponse.class);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().items()).hasSize(1);
        assertThat(res.getBody().totalCount()).isEqualTo(1);
    }

    /** 같은 아바타가 거래 가능 횟수마다 따로 나오므로, 화면이 구분할 수 있게 횟수를 함께 보낸다. */
    @Test
    void avatarRowCarriesTradeRemainCount() {
        ResponseEntity<String> res = rest.getForEntity("/api/market/avatar?class=바드", String.class);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).contains("\"tradeRemainCount\":2");
    }

    @Test
    void avatarWithoutClassIs400() {
        ResponseEntity<String> res = rest.getForEntity("/api/market/avatar?q=하프", String.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void avatarWithBlankClassIs400() {
        ResponseEntity<String> res = rest.getForEntity("/api/market/avatar?class=", String.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void avatarWithClassReturns200() {
        ResponseEntity<MarketSearchResponse> res = rest.getForEntity(
                "/api/market/avatar?class=바드", MarketSearchResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isNotNull();
    }

    @Test
    void avatarWithUnknownPartIs400() {
        ResponseEntity<String> res = rest.getForEntity(
                "/api/market/avatar?class=바드&part=99999", String.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void avatarWithWhitelistedPartReturns200() {
        ResponseEntity<MarketSearchResponse> res = rest.getForEntity(
                "/api/market/avatar?class=바드&part=20005", MarketSearchResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    /**
     * 정렬 화이트리스트는 이제 /avatar에서만 드러난다. 모험의 서는 카테고리 전체 응답이 되면서 정렬 파라미터를
     * 없앴다(클라이언트가 직접 정렬). 지키려는 보장은 그대로다. 업스트림 API는 모르는 Sort를 무시하고 200을 주므로,
     * 검증하지 않은 값은 화면이 정렬했다고 하는데 실제로는 조용히 정렬되지 않는다.
     */
    @Test
    void badSortIs400() {
        ResponseEntity<String> res = rest.getForEntity(
                "/api/market/avatar?class=바드&sort=GRADE", String.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    /**
     * 프론트 zod 계약은 camelCase다. DTO는 {@code @JsonAlias}로 업스트림의 PascalCase를 역직렬화하지만,
     * 클라이언트에는 반드시 camelCase로 직렬화해야 한다. 여기서 원본 JSON 키를 확인해 이를 고정한다. (위의 타입
     * 기반 테스트처럼) 같은 DTO로 왕복하면 PascalCase 유출이 가려지기 때문이다. 실서버 검증에서 잡은 버그다(zod가
     * {@code PageNo}를 거부했다).
     */
    @Test
    void responseJsonUsesCamelCaseKeysNotUpstreamPascalCase() {
        String json = rest.getForObject("/api/market/adventure", String.class);

        assertThat(json).contains("\"pageNo\"", "\"totalCount\"", "\"items\"", "\"currentMinPrice\"");
        assertThat(json).doesNotContain("\"PageNo\"", "\"TotalCount\"", "\"CurrentMinPrice\"", "\"Icon\"");
    }

    @Test
    void classesReturns200() {
        when(client.getMarketOptions()).thenReturn(
                new com.lostark.tracker.market.dto.MarketOptionsResponse(List.of("바드", "버서커")));

        ResponseEntity<String[]> res = rest.getForEntity("/api/market/classes", String[].class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).containsExactly("바드", "버서커");
    }
}
