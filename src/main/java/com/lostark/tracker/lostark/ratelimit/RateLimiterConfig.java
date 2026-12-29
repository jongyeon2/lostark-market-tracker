package com.lostark.tracker.lostark.ratelimit;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * 직접 구현한 Redis 토큰 버킷을 구성한다(D-03/D-04).
 *
 * <p>버킷 파라미터는 실측한 분당 100회 제한(Task 0)보다 일부러 여유를 둔 상수다. 전역 버킷 하나에 90토큰, 분당
 * 90개씩 채운다. {@code @ConfigurationProperties}로 빼는 것은 phase 문맥에 따라 v2로 미뤘다.
 */
@Configuration
public class RateLimiterConfig {

    /** 전역 버킷 하나. API 키 하나에 버킷 하나다(D-03). */
    public static final String BUCKET_KEY = "lostark:ratelimit:tokens";

    /** 실제 분당 100회 제한보다 낮게 둔 여유분(D-04). */
    public static final long CAPACITY = 90;
    public static final double REFILL_PER_SEC = 90.0 / 60.0; // 분당 90토큰

    @Bean
    public RedisScript<Long> tokenBucketScript() {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource("redis/token_bucket.lua"));
        script.setResultType(Long.class);
        return script;
    }

    @Bean
    public RedisTokenBucket redisTokenBucket(StringRedisTemplate redis, RedisScript<Long> tokenBucketScript) {
        return new RedisTokenBucket(redis, tokenBucketScript, BUCKET_KEY, CAPACITY, REFILL_PER_SEC,
                System::currentTimeMillis);
    }

    @Bean
    public ApiCallGate apiCallGate(RedisTokenBucket redisTokenBucket) {
        return new ApiCallGate(redisTokenBucket, millis -> {
            try {
                Thread.sleep(millis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted while waiting for a token", e);
            }
        });
    }
}
