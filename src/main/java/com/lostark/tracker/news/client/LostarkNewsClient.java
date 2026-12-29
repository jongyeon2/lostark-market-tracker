package com.lostark.tracker.news.client;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.module.paramnames.ParameterNamesModule;
import com.lostark.tracker.lostark.client.RecordedCall;
import com.lostark.tracker.lostark.ratelimit.ApiCallGate.Priority;
import com.lostark.tracker.news.dto.NewsDtos.NewsEvent;
import com.lostark.tracker.news.dto.NewsDtos.NewsNotice;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;

/**
 * 대시보드 패널에 쓰는 로스트아크 공식 소식을 읽는다(D-01/D-02). 읽기 전용 GET 두 개({@code /news/events},
 * {@code /news/notices})이며, 수집 클라이언트와 같은 {@code lostark.api.*} base-url과 {@code bearer} 키를 쓴다(키
 * 정규화는 {@code LostarkApiClient}에서 가져왔다: {@code bearer } 접두사와 모든 공백 제거, Task 0의 401 함정). 공개
 * 소식 스키마는 {@code 17.2-NEWS-SPIKE-FINDINGS.md}에서 실측한 것이다. 두 엔드포인트 모두 PascalCase 객체의 최상위
 * JSON 배열을 반환하므로, {@code UPPER_CAMEL_CASE} 이름 전략을 쓰는 전용 {@link ObjectMapper}가
 * {@code Title/Link/StartDate/…}를 camelCase record 컴포넌트로 매핑한다. record가 프론트로 직렬화될 때는 그대로
 * camelCase다.
 *
 * <p>이벤트는 종료임박순({@code endDate} 오름차순), 공지는 최신순({@code date} 내림차순)으로 반환하고 각각
 * {@link #MAX_ITEMS}개로 제한한다(D-04). HTTP·파싱 실패는 {@link com.lostark.tracker.news.service.NewsService}로
 * 전파되고, 그쪽이 마지막 캐시를 유지한다(D-07). 가격이나 키 데이터는 읽거나 기록하지 않는다(D-06). 모르는 추가
 * 필드(예: {@code RewardDate})는 무시하므로 스키마에 필드가 늘어도 조회 경로가 깨지지 않는다.
 */
@Component
public class LostarkNewsClient {

    /** 구역별 표시 상한(D-04). 패널은 전체 피드가 아니라 가장 관련 있는 몇 개만 보여 준다. */
    static final int MAX_ITEMS = 6;

    /** 진행중 판정 시간대 — {@code endDate}가 KST 벽시계 문자열이므로 "지금"도 KST여야 한다. */
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final RestClient restClient;

    /**
     * 수신 전용 매퍼: {@code UPPER_CAMEL_CASE}가 로스트아크의 {@code Title/StartDate/…}를 camelCase record
     * 컴포넌트로 매핑하고, {@code FAIL_ON_UNKNOWN_PROPERTIES=false}가 추가 필드(예: 표시용 DTO에서 의도적으로 뺀
     * {@code RewardDate})를 허용한다.
     */
    private final ObjectMapper newsMapper = JsonMapper.builder()
            .addModule(new ParameterNamesModule())
            .propertyNamingStrategy(PropertyNamingStrategies.UPPER_CAMEL_CASE)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public LostarkNewsClient(RestClient.Builder lostarkRestClientBuilder,
                             @Value("${lostark.api.base-url}") String baseUrl,
                             @Value("${lostark.api.key:}") String apiKey) {
        // LostarkApiClient와 같은 정규화: 선택적 "bearer "/"Bearer " 접두사와 모든 공백을 제거한다(JWT에는 공백이
        // 없다. 줄바꿈된 채 복사하면 공백이 끼어들어 401이 난다, Task 0의 함정).
        String token = apiKey == null ? "" :
                apiKey.strip().replaceFirst("(?i)^bearer\\s+", "").replaceAll("\\s", "");
        // clone()을 써서 여기서 바꾼 base-url이 공용 수집 클라이언트 builder로 새지 않게 한다.
        this.restClient = lostarkRestClientBuilder.clone()
                .baseUrl(baseUrl)
                .defaultHeader("accept", "application/json")
                .defaultHeader("authorization", "bearer " + token)
                .build();
    }

    /**
     * GET {@code /news/events} -> 진행중인 이벤트만, 종료임박순(endDate 오름차순), 최대 {@link #MAX_ITEMS}개.
     *
     * <p>만료 필터는 반드시 정렬과 개수 제한보다 먼저 실행해야 한다. 종료임박순이라 끝난 이벤트가 맨 앞에 온다.
     * 개수를 자른 뒤에 거르면 끝난 이벤트가 {@link #MAX_ITEMS}개 자리를 모두 차지해 실제로 진행 중인 이벤트를
     * 스냅샷에서 밀어낸다(2026-07-15 운영 버그: 7/8에 끝난 이벤트 두 개가 패널 맨 위에 남아 있었다).
     */
    public List<NewsEvent> fetchEvents() {
        List<NewsEvent> events = readArray("/news/events", new TypeReference<List<NewsEvent>>() {
        });
        LocalDateTime nowKst = LocalDateTime.now(KST);
        return events.stream()
                .filter(e -> e.isOngoingAt(nowKst))
                .sorted(Comparator.comparing(NewsEvent::endDate, Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(MAX_ITEMS)
                .toList();
    }

    /** GET {@code /news/notices} -> 공지 최신순(date 내림차순), 최대 {@link #MAX_ITEMS}개. */
    public List<NewsNotice> fetchNotices() {
        List<NewsNotice> notices = readArray("/news/notices", new TypeReference<List<NewsNotice>>() {
        });
        return notices.stream()
                .sorted(Comparator.comparing(NewsNotice::date, Comparator.nullsLast(Comparator.naturalOrder())).reversed())
                .limit(MAX_ITEMS)
                .toList();
    }

    /**
     * GET {@code path}를 호출해 최상위 JSON 배열을 수신용 PascalCase 매퍼로 파싱한다. 본문이 배열이 아니면(예: 상태
     * 핸들러를 빠져나온 오류 본문) 오류를 내지 않고 빈 목록을 반환한다. HTTP 4xx/5xx는 여기 오기 전에 이미 예외가
     * 되어 호출자로 전파된다.
     */
    private <T> List<T> readArray(String path, TypeReference<List<T>> type) {
        String body = restClient.get()
                .uri(path)
                .attribute(Priority.ATTRIBUTE, Priority.NEWS)
                .attribute(RecordedCall.ATTRIBUTE, new RecordedCall("GET " + path, null, null))
                .retrieve()
                .body(String.class);
        if (body == null || body.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = newsMapper.readTree(body);
            if (!root.isArray()) {
                return List.of();
            }
            return newsMapper.convertValue(root, type);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            // 형식이 잘못된 본문. 조회 실패로 드러내어 NewsService가 마지막 캐시를 유지하게 한다(D-07).
            throw new IllegalStateException("Lostark /news parse failure for " + path, e);
        }
    }
}
