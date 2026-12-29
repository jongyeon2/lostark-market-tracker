package com.lostark.tracker.lostark.client;

import com.lostark.tracker.lostark.error.AuthApiException;
import com.lostark.tracker.lostark.error.NonRetryableApiException;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.lostark.error.TransientApiException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 직접 구현한 유한 재시도(COLL-04, D-09/D-10)를 증명한다: 최대 3회 시도, 지수 백오프, 백오프보다 먼저 따르는
 * Retry-After, 치명적 인증 오류와 재시도 불가 오류에는 재시도 없음. 호출을 기록하는 sleeper 덕분에 실제로 기다리지
 * 않고도 시간을 정확히 검증한다.
 */
class RetryPolicyTest {

    private static final class RecordingSleeper implements RetryPolicy.Sleeper {
        final List<Long> sleeps = new ArrayList<>();

        @Override
        public void sleep(long millis) {
            sleeps.add(millis);
        }
    }

    @Test
    void retriesRateLimitedUpToMaxThenThrows() {
        RecordingSleeper sleeper = new RecordingSleeper();
        RetryPolicy policy = new RetryPolicy(3, 100, sleeper);
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> policy.execute(() -> {
            calls.incrementAndGet();
            throw new RateLimitedApiException("429", null);
        })).isInstanceOf(RateLimitedApiException.class);

        assertThat(calls.get()).isEqualTo(3);                  // 3회 시도(최대)
        assertThat(sleeper.sleeps).containsExactly(100L, 200L); // 시도 사이의 지수 백오프
    }

    @Test
    void honorsRetryAfterBeforeExponentialBackoff() {
        RecordingSleeper sleeper = new RecordingSleeper();
        RetryPolicy policy = new RetryPolicy(3, 100, sleeper);
        AtomicInteger calls = new AtomicInteger();

        String result = policy.execute(() -> {
            if (calls.incrementAndGet() == 1) {
                throw new RateLimitedApiException("429", 5); // Retry-After: 5초
            }
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(calls.get()).isEqualTo(2);
        assertThat(sleeper.sleeps).containsExactly(5000L); // 100ms 백오프가 아니라 Retry-After를 따랐다
    }

    @Test
    void retriesTransientThenSucceeds() {
        RecordingSleeper sleeper = new RecordingSleeper();
        RetryPolicy policy = new RetryPolicy(3, 100, sleeper);
        AtomicInteger calls = new AtomicInteger();

        String result = policy.execute(() -> {
            if (calls.incrementAndGet() == 1) {
                throw new TransientApiException("503");
            }
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(calls.get()).isEqualTo(2);
        assertThat(sleeper.sleeps).containsExactly(100L);
    }

    @Test
    void doesNotRetryFatalAuth() {
        RecordingSleeper sleeper = new RecordingSleeper();
        RetryPolicy policy = new RetryPolicy(3, 100, sleeper);
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> policy.execute(() -> {
            calls.incrementAndGet();
            throw new AuthApiException("401");
        })).isInstanceOf(AuthApiException.class);

        assertThat(calls.get()).isEqualTo(1);   // 재시도 없음
        assertThat(sleeper.sleeps).isEmpty();
    }

    @Test
    void doesNotRetryNonRetryable() {
        RecordingSleeper sleeper = new RecordingSleeper();
        RetryPolicy policy = new RetryPolicy(3, 100, sleeper);
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> policy.execute(() -> {
            calls.incrementAndGet();
            throw new NonRetryableApiException("400");
        })).isInstanceOf(NonRetryableApiException.class);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(sleeper.sleeps).isEmpty();
    }
}
