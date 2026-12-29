package com.lostark.tracker.lostark.ratelimit;

import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 직접 구현한 Redis 토큰 버킷(D-03)을 증명한다: Lua를 통한 원자적 소비, 저장된 시각을 기준으로 한 지연 충전, 그리고
 * 핵심(Success Criterion 2)으로 버킷 인스턴스를 새로 만들어도 토큰 수가 Redis에서 복원된다는 것(즉 앱 재시작에도
 * 유지됨).
 *
 * <p>시계를 주입하므로 실제로 기다리지 않고 충전을 결정적으로 검증한다.
 */
@SpringBootTest
class RedisTokenBucketIT extends PostgresRedisContainers {

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    RedisScript<Long> tokenBucketScript;

    private RedisTokenBucket bucket(String key, long capacity, double refillPerSec, LongSupplier clock) {
        return new RedisTokenBucket(redis, tokenBucketScript, key, capacity, refillPerSec, clock);
    }

    @Test
    void consumesUpToCapacityThenThrottles() {
        String key = "test:bucket:" + UUID.randomUUID();
        AtomicLong now = new AtomicLong(1_000_000L);
        // refillPerSec = 0 -> 테스트 중 충전이 없으므로 capacity가 절대 상한이다.
        RedisTokenBucket b = bucket(key, 5, 0.0, now::get);

        for (int i = 0; i < 5; i++) {
            assertThat(b.tryAcquire()).as("acquire %d of capacity", i + 1).isTrue();
        }
        assertThat(b.tryAcquire()).as("6th acquire over capacity is throttled").isFalse();
    }

    @Test
    void lazilyRefillsProportionalToElapsedTime() {
        String key = "test:bucket:" + UUID.randomUUID();
        AtomicLong now = new AtomicLong(2_000_000L);
        // 초당 10토큰. 10개를 모두 쓰고 500ms를 진행 -> 정확히 5토큰이 충전된다.
        RedisTokenBucket b = bucket(key, 10, 10.0, now::get);

        for (int i = 0; i < 10; i++) {
            assertThat(b.tryAcquire()).isTrue();
        }
        assertThat(b.tryAcquire()).as("empty before refill").isFalse();

        now.addAndGet(500); // +0.5초 * 10/초 = 5토큰
        for (int i = 0; i < 5; i++) {
            assertThat(b.tryAcquire()).as("refilled token %d", i + 1).isTrue();
        }
        assertThat(b.tryAcquire()).as("only 5 tokens refilled").isFalse();
    }

    @Test
    void restoresPartialTokenCountAfterRestart() {
        String key = "test:bucket:" + UUID.randomUUID();
        AtomicLong now = new AtomicLong(3_000_000L);

        // 인스턴스 #1이 5토큰 중 3개를 소비하고(2개 남음) Redis에 저장한다.
        RedisTokenBucket first = bucket(key, 5, 0.0, now::get);
        for (int i = 0; i < 3; i++) {
            assertThat(first.tryAcquire()).isTrue();
        }

        // 인스턴스 #2는 앱 재시작을 흉내 낸다. 메모리에 토큰 수가 없는 완전히 새로운 객체이고, 같은 Redis 키와 같은
        // (멈춘) 시계를 쓴다. 전체 용량으로 초기화되지 않고 저장된 2토큰을 봐야 한다.
        RedisTokenBucket afterRestart = bucket(key, 5, 0.0, now::get);
        assertThat(afterRestart.tryAcquire()).as("restored token 1").isTrue();
        assertThat(afterRestart.tryAcquire()).as("restored token 2").isTrue();
        assertThat(afterRestart.tryAcquire()).as("no reset-to-full after restart").isFalse();
    }
}
