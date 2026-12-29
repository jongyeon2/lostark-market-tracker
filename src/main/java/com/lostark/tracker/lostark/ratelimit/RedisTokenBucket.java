package com.lostark.tracker.lostark.ratelimit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * 직접 구현한 클라이언트 측 레이트리미터(D-03/D-04). 상태(토큰 수, 마지막 충전 시각, 429 잠금, 다음 수집 몫)를 모두
 * Redis에 두는 전역 토큰 버킷 하나다. 메모리에는 의도적으로 토큰 필드를 두지 않는다. {@link #tryAcquire}마다 원자적
 * Lua 스크립트로 Redis에서 상태를 읽으므로, api와 worker가 같은 한도를 나눠 쓰고 앱을 재시작해도 토큰 수가
 * 복원된다(Success Criterion 2). 이 재시작 복원 동작이 라이브러리 뒤에 숨지 않고 드러나도록 Bucket4j는 채택하지
 * 않았다.
 *
 * <p>누가 토큰을 쓸 수 있는지는 {@link ApiCallGate}가 정한다. 시계를 주입받으므로(epoch millis의
 * {@link LongSupplier}) 시간에 따른 동작을 결정적으로 테스트할 수 있다. 운영에서는
 * {@link System#currentTimeMillis()}를 연결한다.
 */
public class RedisTokenBucket {

    private static final Logger log = LoggerFactory.getLogger(RedisTokenBucket.class);

    private final StringRedisTemplate redis;
    private final RedisScript<Long> script;
    private final String key;
    private final long capacity;
    private final double refillPerSec;
    private final LongSupplier clockMillis;

    public RedisTokenBucket(StringRedisTemplate redis,
                            RedisScript<Long> script,
                            String key,
                            long capacity,
                            double refillPerSec,
                            LongSupplier clockMillis) {
        this.redis = redis;
        this.script = script;
        this.key = key;
        this.capacity = capacity;
        this.refillPerSec = refillPerSec;
        this.clockMillis = clockMillis;
    }

    /**
     * 토큰 하나를 원자적으로 소비하려고 시도한다. 허용되면 {@code true}, 토큰이 모자라거나 잠겨 있으면
     * {@code false}다. Redis 장애 시에도 fail-closed로 {@code false}를 반환해, 호출자가 리미터를 우회해 호출 제한이
     * 있는 API에 요청을 쏟아 내지 않게 한다.
     *
     * @param keepReserve {@code true}면 다음 수집이 쓸 토큰({@link #reserveForNextCollection})은 남겨 둔다
     */
    public boolean tryAcquire(boolean keepReserve) {
        try {
            Long granted = redis.execute(
                    script,
                    List.of(key),
                    Long.toString(clockMillis.getAsLong()),
                    Long.toString(capacity),
                    Double.toString(refillPerSec),
                    keepReserve ? "1" : "0");
            return granted != null && granted == 1L;
        } catch (RuntimeException ex) {
            // Fail closed: Redis에 닿지 못하면 절대 토큰을 주지 않는다.
            return false;
        }
    }

    /** 이 시간이 지날 때까지 아무에게도 토큰을 주지 않는다. */
    public void closeFor(Duration duration) {
        write(Map.of("closed_until_ms", millisFromNow(duration)));
    }

    /** 다음 수집이 {@code until} 뒤에 {@code calls}번 호출한다고 적어 둔다. */
    public void reserveForNextCollection(int calls, Duration until) {
        write(Map.of("reserve_calls", Integer.toString(calls), "reserve_at_ms", millisFromNow(until)));
    }

    private String millisFromNow(Duration duration) {
        return Long.toString(clockMillis.getAsLong() + duration.toMillis());
    }

    /** 적지 못해도 호출자(수집 틱, API 호출)는 계속한다. Redis가 없으면 어차피 토큰을 얻지 못한다. */
    private void write(Map<String, String> fields) {
        try {
            redis.opsForHash().putAll(key, fields);
        } catch (RuntimeException ex) {
            log.warn("rate limit state not saved ({})", ex.getClass().getSimpleName());
        }
    }
}
