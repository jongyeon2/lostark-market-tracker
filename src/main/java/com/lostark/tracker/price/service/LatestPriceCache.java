package com.lostark.tracker.price.service;

import com.lostark.tracker.price.dto.LatestPriceResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * 품목 하나의 최신가를 위해 직접 구현한 cache-aside 기본 연산(D-01/D-03).
 *
 * <p>키 {@code item:{id}:latest}에 대한 명시적 {@link #get}/{@link #put}/{@link #evict}이며 Spring 캐시 추상화를
 * 쓰지 않는다. 그래서 cache-aside의 양쪽이 모두 드러난다. 읽는 쪽은 미스에서 채우고({@code get} -> DB ->
 * {@code put}), 쓰는 쪽은 스냅샷을 쓸 때 무효화한다({@code evict}). {@link #SAFETY_TTL}은 evict를 놓치더라도 오래된
 * 값이 최대 수집 주기 두어 번까지만 남게 하는 안전장치다. 주된 무효화 신호는 TTL이 아니라 evict다(D-01, TTL만 쓰지
 * 않는 evict-on-write).
 *
 * <p>모든 연산은 fail-open이다. Redis 오류는 삼키고(debug 로그) 미스나 무동작으로 나타나므로, 호출자는 DB 직접
 * 조회로 넘어간다. 따라서 캐시 장애는 가용성이 아니라 지연 시간만 떨어뜨린다(T-0301-02).
 */
@Component
public class LatestPriceCache {

    private static final Logger log = LoggerFactory.getLogger(LatestPriceCache.class);

    /** 안전망 TTL: 수집 틱 2회(10분 fixedDelay). 주된 신호는 evict다(D-01). */
    static final Duration SAFETY_TTL = Duration.ofMinutes(20);

    private final RedisTemplate<String, LatestPriceResponse> redis;

    public LatestPriceCache(RedisTemplate<String, LatestPriceResponse> latestPriceRedisTemplate) {
        this.redis = latestPriceRedisTemplate;
    }

    static String keyFor(long itemId) {
        return "item:" + itemId + ":latest";
    }

    /** 캐시 읽기. 미스나 Redis 장애(fail-open)에는 빈 Optional을 반환한다. */
    public Optional<LatestPriceResponse> get(long itemId) {
        try {
            return Optional.ofNullable(redis.opsForValue().get(keyFor(itemId)));
        } catch (RuntimeException ex) {
            log.debug("latest-price cache get failed for item {} — falling through to DB", itemId);
            return Optional.empty();
        }
    }

    /** 안전망 TTL로 캐시를 채운다. Redis 장애는 삼키고 아무 일도 하지 않는다(fail-open). */
    public void put(long itemId, LatestPriceResponse value) {
        try {
            redis.opsForValue().set(keyFor(itemId), value, SAFETY_TTL);
        } catch (RuntimeException ex) {
            log.debug("latest-price cache put failed for item {} — leaving cache empty", itemId);
        }
    }

    /** 쓰기 시 제거(evict-on-write) 무효화. Redis 장애는 삼키고 아무 일도 하지 않는다(fail-open). */
    public void evict(long itemId) {
        try {
            redis.delete(keyFor(itemId));
        } catch (RuntimeException ex) {
            log.debug("latest-price cache evict failed for item {} — TTL backstop will bound staleness", itemId);
        }
    }
}
