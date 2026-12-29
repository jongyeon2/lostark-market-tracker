package com.lostark.tracker.market.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lostark.tracker.common.web.error.InvalidRequestException;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.lostark.ratelimit.RedisTokenBucket;
import com.lostark.tracker.market.dto.MarketSearchItem;
import com.lostark.tracker.market.dto.MarketSearchResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 아바타·모험의 서 실시간 시세 검색의 요청 시점 서빙 계층. 아무것도 저장하지 않으며, 캐시와 레이트리밋을 적용해
 * {@code POST /markets/items}로 그대로 넘긴다. (지금은 제거된) 1부 GemService를 본떴다. 공용 토큰 버킷 + Redis
 * cache-aside(fail-open)를 써서, 검색이 계량되지 않은 호출 예산을 쓰거나 캐시 장애가 페이지 장애로 번지는 일이
 * 없다.
 *
 * <p><b>저장하지 않고 요청 시점에 조회하는 이유</b>: 추적하는 거래소 품목과 달리 아바타·모험의 서는 이벤트 상관의
 * 대상이 아니고(핵심은 각인서/재료/보석), 아바타는 직업마다 약 9천 개다. 저장해 봐야 분석 없이 부하만 생긴다. 검색
 * 한 번은 (캐시 미스일 때) 최대 API 1회다.
 *
 * <p><b>정렬 화이트리스트는 방어용이 아니라 꼭 필요한 장치다</b>: 업스트림 API는 모르는 Sort/SortCondition을 조용히
 * 무시하고 200을 반환한다. 검증하지 않으면 화면은 정렬했다고 하는데 실제로는 기본 순서로 나온다. 여기서 작은 닫힌
 * 어휘만 변환하고 나머지는 400으로 거부하므로 "정렬했는데 안 바뀐다"가 생길 수 없다.
 */
@Service
public class MarketSearchService {

    private static final Logger log = LoggerFactory.getLogger(MarketSearchService.class);

    /** 짧은 TTL. 시세는 움직이고 미스 비용은 호출 1회다. 페이지를 앞뒤로 넘기는 요청을 흡수할 만큼은 길다. */
    static final Duration CACHE_TTL = Duration.ofMinutes(5);
    /** 직업 목록은 로스트아크가 새 직업을 낼 때만 바뀌므로 오래 캐시한다. */
    static final Duration CLASSES_TTL = Duration.ofHours(6);
    static final String CLASSES_CACHE_KEY = "market:classes";

    /** 모험의 서(말단 카테고리 하나, 직업·부위 없음). */
    static final String ADVENTURE_CATEGORY = "100000";
    static final String ADVENTURE_CACHE_KEY = "market:adventure:all";
    /**
     * 미스 비용이 1회가 아니라 약 14회라 {@link #CACHE_TTL}보다 길다. 페이지를 아무리 많이 써도 모험의 서 호출을
     * 10분당 14회로 묶는 값이다.
     */
    static final Duration ADVENTURE_TTL = Duration.ofMinutes(10);
    /**
     * 페이지 반복의 절대 상한. 모험의 서는 약 140개로, API가 고정한 PageSize 10이면 14페이지다. 50이면 카테고리가
     * 늘어날 여유가 있고, 업스트림이 도달할 수 없는 totalCount를 돌려주더라도 반드시 끝난다(그러지 않으면 계속
     * 품목을 내주는 페이지 때문에 영원히 돌며 수집기의 토큰 예산을 태운다).
     */
    static final int ADVENTURE_MAX_PAGES = 50;

    /** 프론트 정렬 키 -> 업스트림 Sort. 닫힌 어휘이며 그 밖의 값은 400이다(클래스 문서 참고). */
    private static final Map<String, String> SORT = Map.of(
            "min_price", "CURRENT_MIN_PRICE",
            "recent_price", "RECENT_PRICE");
    /** Frontend direction -> upstream SortCondition. ASC = 낮은가격순, DESC = 높은가격순. */
    private static final Map<String, String> DIRECTION = Map.of(
            "asc", "ASC",
            "desc", "DESC");

    private final LostarkApiClient client;
    private final RedisTokenBucket rateLimiter;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public MarketSearchService(LostarkApiClient client,
                               RedisTokenBucket rateLimiter,
                               StringRedisTemplate redis,
                               ObjectMapper objectMapper) {
        this.client = client;
        this.rateLimiter = rateLimiter;
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    /**
     * 카테고리 하나를 검색한다. 직업 필터는 선택이고 정렬과 페이지를 지정한다. {@code sortKey}/{@code dirKey}는
     * 프론트 어휘(min_price/recent_price, asc/desc)이며 여기서 화이트리스트로 검증한다. 모르는 값은 조용히 무시되는
     * 업스트림 기본값이 아니라 400이다. 캐시 히트는 API 예산을 쓰지 않는다.
     */
    public MarketSearchResponse search(String categoryCode, String characterClass, String itemName,
                                       int page, String sortKey, String dirKey) {
        String apiSort = SORT.get(sortKey);
        String apiDir = DIRECTION.get(dirKey);
        if (apiSort == null) {
            throw new InvalidRequestException("정렬 기준이 올바르지 않습니다 (min_price | recent_price)");
        }
        if (apiDir == null) {
            throw new InvalidRequestException("정렬 방향이 올바르지 않습니다 (asc | desc)");
        }
        if (page < 1) {
            throw new InvalidRequestException("페이지는 1 이상이어야 합니다");
        }

        String cacheKey = cacheKey(categoryCode, characterClass, itemName, page, sortKey, dirKey);
        MarketSearchResponse cached = readCache(cacheKey);
        if (cached != null) {
            return cached;
        }

        // 수집기가 쓰는 것과 같은 공용 버킷이다. "API 키 하나, 버킷 하나"(D-03). 검색이 이를 건너뛰면 10분 수집
        // 틱과 겹쳐 실제 429가 날 수 있다(Phase 26 보석 버그). Core Value가 요청 시점 검색보다 우선이므로, 수집기
        // 예산을 몰래 빼앗는 대신 검색을 실패시킨다.
        if (!rateLimiter.tryAcquire()) {
            throw new RateLimitedApiException("검색 요청이 많습니다. 잠시 후 다시 시도해 주세요.", null);
        }

        MarketSearchResponse fresh = client.searchMarket(
                categoryCode, characterClass, itemName, page, apiSort, apiDir);
        writeCache(cacheKey, fresh, CACHE_TTL);
        return fresh;
    }

    /**
     * 대륙별 분류 화면용으로 모험의 서 전체 품목(약 140개)을 한 응답에 담는다.
     *
     * <p><b>한 페이지가 아니라 카테고리 전체인 이유</b>: 한 대륙의 수집품 7개가 약 14페이지 전체에 흩어져 있다.
     * 업스트림 API에는 대륙 필터가 없고 카테고리 100000에는 하위 카테고리도 없어(실측), 페이지 요청 하나로는
     * "루테란 서부 7개"를 만들 수 없다. 이름으로 7번 검색하면 호출이 7회 들고 부분 일치 이름까지 딸려 온다.
     *
     * <p>대가는 캐시 미스 때 약 14회 호출이며, 수집기와 같은 공용 버킷에서 쓴다(D-03). 반복 중에 버킷이 바닥날 수
     * 있는데, 그때는 수집기 예산을 빼앗지 않고 요청을 실패시킨다. Core Value가 요청 시점 검색보다
     * 우선이다({@link #search}와 같은 규칙). 전체로 보면 10분 TTL 덕분에 저렴하다. 아무리 많이 둘러봐도 모험의 서
     * 호출이 10분당 14회로 묶인다. 이전의 페이지 단위 방식은 페이지를 넘길 때마다 호출을 썼다.
     *
     * <p>정렬과 필터는 여기서 하지 않는다. 호출자(프론트)가 대륙 매핑을 갖고 이 140행에서 검색·정렬을 직접 하므로,
     * 대륙을 바꿔도 호출이 들지 않는다.
     */
    public MarketSearchResponse getAdventureAll() {
        MarketSearchResponse cached = readCache(ADVENTURE_CACHE_KEY);
        if (cached != null) {
            return cached;
        }

        List<MarketSearchItem> all = new ArrayList<>();
        int totalCount = 0;
        for (int page = 1; page <= ADVENTURE_MAX_PAGES; page++) {
            if (!rateLimiter.tryAcquire()) {
                throw new RateLimitedApiException("검색 요청이 많습니다. 잠시 후 다시 시도해 주세요.", null);
            }
            MarketSearchResponse chunk = client.searchMarket(
                    ADVENTURE_CATEGORY, null, null, page, "CURRENT_MIN_PRICE", "ASC");
            totalCount = chunk.totalCount();
            all.addAll(chunk.items());
            // 빈 페이지도 반복을 끝낸다. 도달할 수 없는 totalCount 때문에 영원히 돌면 안 된다.
            if (chunk.items().isEmpty() || all.size() >= totalCount) {
                break;
            }
        }

        MarketSearchResponse fresh = new MarketSearchResponse(1, all.size(), totalCount, all);
        writeCache(ADVENTURE_CACHE_KEY, fresh, ADVENTURE_TTL);
        return fresh;
    }

    /** 아바타 직업 드롭다운에 쓰는 플레이 가능 직업 30종. 오래 캐시한다({@link #CLASSES_TTL} 참고). */
    public List<String> getClasses() {
        List<String> cached = readClassesCache();
        if (cached != null) {
            return cached;
        }
        if (!rateLimiter.tryAcquire()) {
            throw new RateLimitedApiException("잠시 후 다시 시도해 주세요.", null);
        }
        List<String> classes = client.getMarketOptions().classes();
        writeClassesCache(classes);
        return classes;
    }

    private static String cacheKey(String categoryCode, String characterClass, String itemName,
                                   int page, String sortKey, String dirKey) {
        return String.join(":", "market",
                categoryCode,
                characterClass == null ? "" : characterClass,
                itemName == null ? "" : itemName,
                sortKey, dirKey, String.valueOf(page));
    }

    private MarketSearchResponse readCache(String key) {
        try {
            String json = redis.opsForValue().get(key);
            if (json == null || json.isBlank()) {
                return null;
            }
            return objectMapper.readValue(json, MarketSearchResponse.class);
        } catch (Exception e) {
            log.debug("market cache read failed ({}) — rebuilding", e.getClass().getSimpleName());
            return null;
        }
    }

    private void writeCache(String key, MarketSearchResponse value, Duration ttl) {
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(value), ttl);
        } catch (Exception e) {
            // fail-open: 페이지를 실패시키는 것보다 캐시 없이 서빙하는 편이 낫다(GemService 선례).
            log.debug("market cache write failed ({}) — serving uncached", e.getClass().getSimpleName());
        }
    }

    private List<String> readClassesCache() {
        try {
            String json = redis.opsForValue().get(CLASSES_CACHE_KEY);
            if (json == null || json.isBlank()) {
                return null;
            }
            return objectMapper.readValue(json, new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {
            });
        } catch (Exception e) {
            log.debug("market classes cache read failed ({}) — rebuilding", e.getClass().getSimpleName());
            return null;
        }
    }

    private void writeClassesCache(List<String> classes) {
        try {
            redis.opsForValue().set(CLASSES_CACHE_KEY, objectMapper.writeValueAsString(classes), CLASSES_TTL);
        } catch (Exception e) {
            log.debug("market classes cache write failed ({}) — serving uncached", e.getClass().getSimpleName());
        }
    }
}
