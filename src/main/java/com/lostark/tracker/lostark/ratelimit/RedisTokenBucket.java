package com.lostark.tracker.lostark.ratelimit;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;
import java.util.function.LongSupplier;

/**
 * 직접 구현한 클라이언트 측 레이트리미터(D-03/D-04). 상태(토큰 수 + 마지막 충전 시각)를 모두 Redis에 두는 전역 토큰
 * 버킷 하나다. 메모리에는 의도적으로 토큰 필드를 두지 않는다. {@link #tryAcquire()}마다 원자적 Lua 스크립트로
 * Redis에서 토큰 수를 읽으므로, 동시 요청에서도 정확히 제한하고 앱을 재시작해도 토큰 수가 복원된다(Success
 * Criterion 2). 이 재시작 복원 동작이 라이브러리 뒤에 숨지 않고 드러나도록 Bucket4j는 채택하지 않았다.
 *
 * <p>시계를 주입받으므로(epoch millis의 {@link LongSupplier}) 토큰 충전을 결정적으로 테스트할 수 있다. 운영에서는
 * {@link System#currentTimeMillis()}를 연결한다.
 */
public class RedisTokenBucket {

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

    /** 토큰 하나를 소비하려고 시도한다. 허용되면 {@code true}, 제한되면 {@code false}를 반환한다. */
    public boolean tryAcquire() {
        return tryAcquire(1);
    }

    /**
     * {@code permits}개의 토큰을 원자적으로 소비하려고 시도한다. Redis 장애 시에는 fail-closed로
     * 동작해({@code false} 반환), 호출자가 리미터를 우회해 호출 제한이 있는 API에 요청을 쏟아 내지 않고 스스로
     * 멈추게 한다.
     */
    public boolean tryAcquire(int permits) {
        try {
            Long granted = redis.execute(
                    script,
                    List.of(key),
                    Long.toString(clockMillis.getAsLong()),
                    Long.toString(capacity),
                    Double.toString(refillPerSec),
                    Integer.toString(permits));
            return granted != null && granted == 1L;
        } catch (RuntimeException ex) {
            // Fail closed: Redis에 닿지 못하면 절대 토큰을 주지 않는다.
            return false;
        }
    }
}
