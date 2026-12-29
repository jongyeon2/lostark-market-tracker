package com.lostark.tracker.spike;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 로스트아크 Open API용 읽기 전용 스파이크 클라이언트(D-03 RestClient). 각 엔드포인트의 응답 전체(상태 + 헤더 +
 * 원본 본문)를 반환해, 데이터 모델을 확정하기 전에 실제 필드와 레이트리밋 헤더를 살펴볼 수 있게 한다. 저장도 파싱도
 * 하지 않는다.
 *
 * <p>스파이크를 거치며 엔드포인트를 하나씩 늘려 왔고, 각각 추측하지 않고 측정해야 했던 질문에 답한다:
 * {@code markets/*}(Task 0 필드, Phase 12 카테고리, Phase 17.4 일별 Stats)와 {@code news/*}(Phase 17.2 DTO 매핑).
 * Phase 24의 {@code auctions/*} 스파이크는 2부 경매장 API 변경(API V11.0.0, 2026-12)과 함께 제거했다.
 *
 * <p>{@code spike} 프로필에서만 활성화되고 {@code @Disabled} 스파이크 테스트({@link MarketsApiSpikeTest} 등)로만
 * 실행한다. 일반 실행이나 CI에는 절대 연결되지 않는다.
 */
@Component
@Profile("spike")
public class LostarkSpikeClient {

    private final RestClient restClient;

    public LostarkSpikeClient(@Value("${lostark.api.base-url}") String baseUrl,
                              @Value("${lostark.api.key:}") String apiKey) {
        // 설정된 키를 정규화한다: 선택적 "bearer "/"Bearer " 접두사를 떼고 모든 공백을 제거한다. JWT에는 공백이
        // 없지만 줄바꿈된 화면에서 복사하면 공백이 끼어들고(Task 0 스파이크에서 확인), 서명이 깨져 401이 난다.
        String token = apiKey == null ? "" :
                apiKey.strip().replaceFirst("(?i)^bearer\\s+", "").replaceAll("\\s", "");
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("accept", "application/json")
                // 포털 문서의 인증 헤더: "Authorization: bearer {token}". 키는 환경 변수에서만 온다.
                .defaultHeader("authorization", "bearer " + token)
                .build();
    }

    /**
     * GET {@code /markets/options}. 전체 카테고리 트리를 반환한다. 말단 {@code CategoryCode}는
     * {@code Categories[].Subs[].Code}에 있다(Task 0에서 확인: 상위 코드는 {@code TotalCount:0}을 반환하고 말단만
     * 품목을 반환한다). Phase 12 스파이크는 선별 목록을 확정하기 전에 유물 각인서(40000)와 융화재료의 말단 코드를
     * 실측으로 확인하려고 이 값을 읽는다. 상태 + 헤더 + 원본 본문을 반환하며 저장하지 않는다.
     */
    public ResponseEntity<String> getMarketOptions() {
        return restClient.get()
                .uri("/markets/options")
                .retrieve()
                .toEntity(String.class);
    }

    /**
     * {@code /markets/items}에 POST 한 번. CategoryCode 50010은 "재련 재료"로, Task 0 스파이크에서 품목을 반환하는
     * 말단 카테고리임을 확인했다. {@code ItemName}은 값이 있을 때만 추가한다(이름이 비면 카테고리 전체를 조회).
     * 상태 + 헤더 + 원본 본문을 반환한다.
     *
     * <p>하위 호환용 오버로드: Task 0의 말단 코드로 {@link #searchMarketItems(int, String)}에 위임하므로 기존
     * 호출자(와 원래 스파이크 케이스)가 그대로 동작한다.
     */
    public ResponseEntity<String> searchMarketItems(String itemName) {
        return searchMarketItems(50010, itemName);
    }

    /**
     * {@code CategoryCode}를 파라미터로 받는 POST {@code /markets/items}. Phase 12 스파이크가 같은 요청 형태로 유물
     * 각인서 카테고리(40000)와 융화재료 말단 카테고리를 조회할 수 있다. {@code CategoryCode}는 말단이어야 하며(상위
     * 코드는 {@code TotalCount:0}), {@code ItemName}은 값이 있을 때만 추가하는 선택 필터다. 상태 + 헤더 + 원본
     * 본문을 반환한다.
     */
    public ResponseEntity<String> searchMarketItems(int categoryCode, String itemName) {
        return searchMarketItems(categoryCode, itemName, 1, "ASC");
    }

    /**
     * {@code PageNo} + {@code SortCondition}을 받는 오버로드. 스파이크에서 페이지를 넘기고 정렬할 수 있다. 예:
     * {@code DESC}(비싼 순)로 정렬하면 싼 순 1페이지에서는 보이지 않는 최고 티어 품목이 나온다(Phase 22b: 상급재련
     * [19-20] 티어 확인). 그 밖의 요청 형태는 같다.
     */
    public ResponseEntity<String> searchMarketItems(int categoryCode, String itemName, int pageNo, String sortCondition) {
        String nameField = (itemName == null || itemName.isBlank())
                ? ""
                : "\"ItemName\": \"%s\",%n".formatted(itemName);
        String requestBody = """
                {
                  %s"CategoryCode": %d,
                  "Sort": "CURRENT_MIN_PRICE",
                  "PageNo": %d,
                  "SortCondition": "%s"
                }
                """.formatted(nameField, categoryCode, pageNo, sortCondition);

        return restClient.post()
                .uri("/markets/items")
                .contentType(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .toEntity(String.class);
    }

    /**
     * GET {@code /markets/items/{id}}. {@code Stats[]}에 일별 {@code {Date, AvgPrice, TradeCount}}가 담긴 품목
     * 상세다(avg_price/trade_count를 제공한다는 근거가 된 소스).
     */
    public ResponseEntity<String> getItemDetail(long itemId) {
        return restClient.get()
                .uri("/markets/items/{id}", itemId)
                .retrieve()
                .toEntity(String.class);
    }

    /**
     * GET {@code /news/events}. 현재 진행 중인 게임 이벤트. 공개 메타데이터뿐이며(포털 문서 기준
     * 제목/링크/시작·종료일/썸네일/보상일) 가격이나 키 데이터는 없다. Phase 17.2 스파이크(D-05)는 17.2-02에서
     * 파서를 구현하기 전에 EventDTO 필드 매핑을 확정하려고 이 값을 읽는다. 요청 형태는
     * {@link #getMarketOptions()}와 같은 본문 없는 읽기 전용 GET이다. 상태 + 헤더 + 원본 본문을 반환하며 저장하지
     * 않는다.
     */
    public ResponseEntity<String> getNewsEvents() {
        return restClient.get()
                .uri("/news/events")
                .retrieve()
                .toEntity(String.class);
    }

    /**
     * GET {@code /news/notices}. 공식 공지. 공개 메타데이터뿐이며(포털 문서 기준 제목/날짜/링크/타입) 가격이나 키
     * 데이터는 없다. Phase 17.2 스파이크(D-05)는 17.2-02 전에 NoticeDTO 필드 매핑을 확정하려고 이 값을 읽는다. 본문
     * 없는 읽기 전용 GET이다. 상태 + 헤더 + 원본 본문을 반환하며 저장하지 않는다.
     */
    public ResponseEntity<String> getNewsNotices() {
        return restClient.get()
                .uri("/news/notices")
                .retrieve()
                .toEntity(String.class);
    }
}
