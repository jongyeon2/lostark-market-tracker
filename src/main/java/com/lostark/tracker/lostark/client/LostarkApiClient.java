package com.lostark.tracker.lostark.client;

import com.lostark.tracker.lostark.dto.ItemDetailResponse;
import com.lostark.tracker.lostark.dto.MarketItemsResponse;
import com.lostark.tracker.lostark.dto.MarketStat;
import com.lostark.tracker.lostark.error.AuthApiException;
import com.lostark.tracker.lostark.error.NonRetryableApiException;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.lostark.error.TransientApiException;
import com.lostark.tracker.lostark.ratelimit.ApiCallGate.Priority;
import com.lostark.tracker.market.dto.MarketOptionsResponse;
import com.lostark.tracker.market.dto.MarketSearchResponse;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 운영용 거래소 클라이언트(실제 수집에서 Task 0 스파이크를 대체). 하는 일:
 * <ul>
 *   <li>설정된 키를 정규화하고({@code bearer } 접두사와 모든 공백 제거, Task 0에서 겪은 401 함정)
 *   {@code Authorization: bearer <token>}을 보낸다.</li>
 *   <li>품목마다 {@code POST /markets/items}(CategoryCode + ItemName)를 호출한다(D-05).</li>
 *   <li>모든 HTTP 결과를 서로 다른 타입의 예외로 변환한다(COLL-04 분류): 401/403 -&gt; {@link AuthApiException},
 *   429 -&gt; {@link RateLimitedApiException}, 5xx / I-O 타임아웃 -&gt;
 *   {@link TransientApiException}, 그 밖의 4xx -&gt; {@link NonRetryableApiException}.</li>
 * </ul>
 * 키는 절대 로그나 예외 메시지에 남기지 않는다(D-08). 호출별 연결/읽기 타임아웃은 {@link ApiClientConfig}가
 * 주입하는 builder에 설정한다(D-07).
 */
public class LostarkApiClient {

    /**
     * 로스트아크 응답을 읽는 규칙. Jackson 3은 숫자 하나만 비어 있어도 응답 전체를 거부하는 것이 기본값이라, 쓰지도 않는
     * {@code PageNo}가 빠지면 수집이 통째로 실패한다. Jackson 2 때처럼 비어 있으면 0으로 읽는다. 품목 번호가 0인 행은
     * 어떤 품목과도 맞지 않아 버려지고, 가격은 {@code Long}이라 0이 아니라 null로 남는다. 우리 API가 요청을 읽는
     * 규칙은 바꾸지 않는다.
     */
    private static final JsonMapper RESPONSE_READER = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .disable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private final RestClient restClient;

    public LostarkApiClient(RestClient.Builder builder, String baseUrl, String apiKey) {
        // 정규화: 선택적 "bearer "/"Bearer " 접두사를 떼고 모든 공백을 제거한다. JWT에는 공백이 없지만, 줄바꿈된
        // 화면에서 복사하면 공백이 끼어들어 401이 난다(Task 0).
        String token = apiKey == null ? "" :
                apiKey.strip().replaceFirst("(?i)^bearer\\s+", "").replaceAll("\\s", "");
        this.restClient = builder
                .configureMessageConverters(converters -> converters.registerDefaults()
                        .withJsonConverter(new JacksonJsonHttpMessageConverter(RESPONSE_READER)))
                .baseUrl(baseUrl)
                .defaultHeader("accept", "application/json")
                .defaultHeader("authorization", "bearer " + token)
                .build();
    }

    /**
     * {@code categoryCode}(말단 코드)의 거래소 목록을 {@code itemName}으로 걸러 조회한다. 파싱한 응답 전체를
     * 반환하며, 원하는 품목은 호출자가 Id로 찾는다(D-05).
     *
     * @param collectionRunId 응답 원본에 함께 남길 수집 실행 id(없으면 null). 요청 내용에는 영향이 없다
     * @throws AuthApiException 401/403 (치명적, 재시도 금지)
     * @throws RateLimitedApiException 429 또는 게이트가 호출을 내보내지 않음
     * @throws TransientApiException 5xx 또는 I/O / 읽기 타임아웃 (재시도 가능)
     * @throws NonRetryableApiException 그 밖의 4xx (가볍게 건너뜀)
     */
    public MarketItemsResponse searchMarketItems(String categoryCode, String itemName, Long collectionRunId) {
        String requestBody = """
                {
                  "Sort": "CURRENT_MIN_PRICE",
                  "CategoryCode": %s,
                  "ItemName": "%s",
                  "PageNo": 1,
                  "SortCondition": "ASC"
                }
                """.formatted(categoryCode, itemName == null ? "" : itemName.replace("\"", "\\\""));

        try {
            return restClient.post()
                    .uri("/markets/items")
                    .attribute(Priority.ATTRIBUTE, Priority.COLLECT)
                    .attribute(RecordedCall.ATTRIBUTE, new RecordedCall(
                            "POST /markets/items", categoryCode + ":" + itemName, collectionRunId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .onStatus(s -> s.value() == 401 || s.value() == 403,
                            (req, res) -> {
                                throw new AuthApiException("Lostark auth failed (HTTP " + res.getStatusCode().value() + ")");
                            })
                    .onStatus(s -> s.value() == 429,
                            (req, res) -> {
                                throw new RateLimitedApiException("Lostark rate limited (HTTP 429)");
                            })
                    .onStatus(HttpStatusCode::is5xxServerError,
                            (req, res) -> {
                                throw new TransientApiException("Lostark server error (HTTP " + res.getStatusCode().value() + ")");
                            })
                    .onStatus(HttpStatusCode::is4xxClientError,
                            (req, res) -> {
                                throw new NonRetryableApiException("Lostark client error (HTTP " + res.getStatusCode().value() + ")");
                            })
                    .body(MarketItemsResponse.class);
        } catch (ResourceAccessException e) {
            // 연결/읽기 타임아웃 또는 그 밖의 I/O 오류는 일시적 오류다(D-10). 메시지에 키를 담지 않는다.
            throw new TransientApiException("Lostark I/O or timeout", e);
        }
    }

    /**
     * Phase 17.4 백필용으로 품목 하나의 상세({@code Stats[]} = 최근 약 14일의 일별 체결 평균)를 조회한다(D-01 소스
     * ②). 읽기 전용 GET이며 {@link #searchMarketItems}와 똑같은 오류 분류를 쓴다: 401/403 치명적 인증 오류, 429
     * 호출 제한, 5xx / I-O 일시적 오류, 그 밖의 4xx 재시도 불가. 키는 절대 로그나 메시지에 남기지
     * 않는다.
     *
     * <p>이 엔드포인트는 단일 객체가 아니라 품목 상세 객체(각각 {@code Stats} 포함)의 최상위 JSON 배열을
     * 반환한다(실제 API로 확인). id 하나에 원소가 둘 이상일 수 있다. 각인서는 {@code Stats}가 모두 0인 귀속·1회
     * 거래 원소와 실제 약 14일 시계열을 가진 자유 거래 원소를 함께 반환하며, {@code details[0]}은 귀속 쪽이다.
     * 그래서 무조건 첫 원소를 쓰지 않고, {@link #selectTradedDetail}이 Stats에 실제 거래가 가장 많은 원소를
     * 고른다(재료는 원소가 하나라 영향이 없다).
     *
     * @throws AuthApiException 401/403 (치명적, 재시도 금지)
     * @throws RateLimitedApiException 429 또는 게이트가 호출을 내보내지 않음
     * @throws TransientApiException 5xx 또는 I/O / 읽기 타임아웃 (재시도 가능)
     * @throws NonRetryableApiException 그 밖의 4xx (가볍게 건너뜀)
     */
    public ItemDetailResponse getItemDetail(long itemId) {
        return selectTradedDetail(getItemDetails(itemId));
    }

    /**
     * 같은 Id의 상세 원소 배열을 그대로 돌려준다(오류 분류는 {@link #getItemDetail}과 같다). 2부 주문서처럼 원소마다
     * {@code TradeRemainCount}가 다른 품목은 호출자가 거래 조건으로 원소를 고른다 — Id당 한 번만 호출해 거래 조건별
     * 품목들이 나눠 쓰게 하려는 것(공유 레이트리밋 예산 절약, part2-domain.md §6.3).
     */
    public List<ItemDetailResponse> getItemDetails(long itemId) {
        try {
            ItemDetailResponse[] details = restClient.get()
                    .uri("/markets/items/{id}", itemId)
                    .attribute(Priority.ATTRIBUTE, Priority.BACKFILL)
                    .attribute(RecordedCall.ATTRIBUTE, new RecordedCall(
                            "GET /markets/items/{id}", String.valueOf(itemId), null))
                    .retrieve()
                    .onStatus(s -> s.value() == 401 || s.value() == 403,
                            (req, res) -> {
                                throw new AuthApiException("Lostark auth failed (HTTP " + res.getStatusCode().value() + ")");
                            })
                    .onStatus(s -> s.value() == 429,
                            (req, res) -> {
                                throw new RateLimitedApiException("Lostark rate limited (HTTP 429)");
                            })
                    .onStatus(HttpStatusCode::is5xxServerError,
                            (req, res) -> {
                                throw new TransientApiException("Lostark server error (HTTP " + res.getStatusCode().value() + ")");
                            })
                    .onStatus(HttpStatusCode::is4xxClientError,
                            (req, res) -> {
                                throw new NonRetryableApiException("Lostark client error (HTTP " + res.getStatusCode().value() + ")");
                            })
                    .body(ItemDetailResponse[].class);
            return details == null ? List.of() : List.of(details);
        } catch (ResourceAccessException e) {
            // 연결/읽기 타임아웃 또는 그 밖의 I/O 오류는 일시적 오류다(D-10). 메시지에 키를 담지 않는다.
            throw new TransientApiException("Lostark I/O or timeout", e);
        }
    }

    /**
     * 거래소 검색 기능(아바타·모험의 서 실시간 조회)용 조회. 페이지·정렬을 지정하고 선택적으로 직업을 거르는
     * {@code POST /markets/items}다. 수집기용으로 CURRENT_MIN_PRICE/ASC/PageNo1을 고정하고 Grade/Icon을 버리는
     * {@link #searchMarketItems}와 달리, 모든 조건을 그대로 전달하고 그 필드를 유지한
     * {@link MarketSearchResponse}를 반환한다.
     *
     * <p>본문은 손으로 조립한 문자열이 아니라 RestClient의 Jackson 변환기가 직렬화하는 {@link Map}이다. 그래서 한글
     * {@code characterClass}/{@code itemName}이 올바른 UTF-8로 나가고 JSON 이스케이프도 안전하다(text block에서
     * {@code \"}를 직접 이스케이프하는 방식은 둘 다 보장하지 못한다). 빈 직업/이름 필드는 생략한다. 빈
     * {@code CharacterClass}는 필터 없음과 같은 요청이 아니기 때문이다(모험의 서에는 직업이 아예 없다).
     *
     * <p>{@code sort}/{@code sortCondition}은 호출자(MarketSearchService)가 호출 전에 화이트리스트로 검증해야 한다.
     * API는 모르는 값을 조용히 무시하고 기본 순서로 200을 반환하므로, 검증하지 않은 값은 아무 효과 없이 동작한
     * 것처럼 보인다.
     *
     * <p>오류 분류는 수집 경로와 같다({@link #applyErrorTaxonomy} 참고).
     */
    public MarketSearchResponse searchMarket(String categoryCode, String characterClass, String itemName,
                                             int pageNo, String sort, String sortCondition) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("Sort", sort);
        body.put("CategoryCode", Integer.parseInt(categoryCode));
        body.put("PageNo", pageNo);
        body.put("SortCondition", sortCondition);
        if (itemName != null && !itemName.isBlank()) {
            body.put("ItemName", itemName);
        }
        if (characterClass != null && !characterClass.isBlank()) {
            body.put("CharacterClass", characterClass);
        }
        try {
            return applyErrorTaxonomy(restClient.post()
                    .uri("/markets/items")
                    .attribute(Priority.ATTRIBUTE, Priority.USER_SEARCH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve())
                    .body(MarketSearchResponse.class);
        } catch (ResourceAccessException e) {
            throw new TransientApiException("Lostark I/O or timeout", e);
        }
    }

    /**
     * 아바타 직업 드롭다운에 쓰는 플레이 가능 직업 30종을 {@code GET /markets/options}로 조회한다. 목록은
     * 로스트아크가 새 직업을 낼 때만 바뀌므로 호출자가 오래 캐시한다. 오류 분류는 다른 경로와 같다.
     */
    public MarketOptionsResponse getMarketOptions() {
        try {
            return applyErrorTaxonomy(restClient.get()
                    .uri("/markets/options")
                    .attribute(Priority.ATTRIBUTE, Priority.USER_SEARCH)
                    .retrieve())
                    .body(MarketOptionsResponse.class);
        } catch (ResourceAccessException e) {
            throw new TransientApiException("Lostark I/O or timeout", e);
        }
    }

    /**
     * 공용 HTTP 상태 → 타입별 예외 변환(COLL-04). {@link #searchMarketItems}/{@link #getItemDetail}에 인라인으로
     * 있는 분류와 같으며, 거래소 검색 경로는 여기를 거치므로 앞으로는 변환 규칙이 한곳에 모인다. 401/403 →
     * {@link AuthApiException}, 429 → {@link RateLimitedApiException}, 5xx / I-O →
     * {@link TransientApiException}, 그 밖의 4xx → {@link NonRetryableApiException}. 키나 비밀값은 절대 메시지에
     * 들어가지 않는다(D-08).
     */
    private static RestClient.ResponseSpec applyErrorTaxonomy(RestClient.ResponseSpec spec) {
        return spec
                .onStatus(s -> s.value() == 401 || s.value() == 403,
                        (req, res) -> {
                            throw new AuthApiException("Lostark auth failed (HTTP " + res.getStatusCode().value() + ")");
                        })
                .onStatus(s -> s.value() == 429,
                        (req, res) -> {
                            throw new RateLimitedApiException("Lostark rate limited (HTTP 429)");
                        })
                .onStatus(HttpStatusCode::is5xxServerError,
                        (req, res) -> {
                            throw new TransientApiException("Lostark server error (HTTP " + res.getStatusCode().value() + ")");
                        })
                .onStatus(HttpStatusCode::is4xxClientError,
                        (req, res) -> {
                            throw new NonRetryableApiException("Lostark client error (HTTP " + res.getStatusCode().value() + ")");
                        });
    }

    /**
     * 상세 배열에서 실제 거래 시계열을 가진 원소 하나를 고른다. 이 엔드포인트는 id 하나에 여러 원소를 반환할 수
     * 있다(각인서: Stats가 모두 0인 귀속·1회 거래 원소와 실제 시계열을 가진 자유 거래 원소. {@code details[0]}은
     * 귀속 쪽이다). Stats의 {@code TradeCount} 합이 가장 큰 원소를 고르므로 순서나 TradeRemainCount에 의존하지
     * 않는다. 재료는 원소가 하나라 영향이 없고, 배열이 비었거나 모두 0이면 첫 원소의 (빈) Stats가 나온다.
     */
    /** 거래 조건 구분이 없는 품목용: 실제 거래가 가장 많은 원소(각인서의 귀속 1회 원소는 Stats가 전부 0). */
    public static ItemDetailResponse selectTradedDetail(List<ItemDetailResponse> details) {
        if (details == null || details.isEmpty()) {
            return new ItemDetailResponse(List.of());
        }
        ItemDetailResponse best = details.get(0);
        long bestTrades = totalTradeCount(best);
        for (ItemDetailResponse candidate : details) {
            long trades = totalTradeCount(candidate);
            if (trades > bestTrades) {
                best = candidate;
                bestTrades = trades;
            }
        }
        return best;
    }

    private static long totalTradeCount(ItemDetailResponse detail) {
        long sum = 0;
        for (MarketStat stat : detail.stats()) {
            if (stat.tradeCount() != null) {
                sum += stat.tradeCount();
            }
        }
        return sum;
    }
}
