package com.lostark.tracker.lostark.client;

import com.lostark.tracker.lostark.error.TransientApiException;

import java.util.function.Supplier;

/**
 * 직접 구현한 명시적 유한 재시도(D-09/D-10). 정책이 코드에 드러나고 단위 테스트할 수 있도록 의도적으로
 * {@code @Retryable} AOP를 쓰지 않는다(직접 구현한 토큰 버킷과 같은 방침).
 *
 * <ul>
 *   <li>{@link TransientApiException}만 지수 백오프로 {@code maxAttempts}까지 재시도한다.</li>
 *   <li>{@code AuthApiException}(치명적)과 {@code NonRetryableApiException}은 재시도하지 않는다. 첫 시도에서 바로
 *   전파된다.</li>
 *   <li>{@code RateLimitedApiException}도 재시도하지 않는다. 429를 받으면 {@code ApiCallGate}가 모든 호출을 멈추므로,
 *   여기서 기다리면 수집 스레드만 붙잡혀 뒤의 품목까지 시간 초과로 잘못 기록된다.</li>
 * </ul>
 *
 * {@link Sleeper}를 주입받으므로 테스트는 실제로 기다리지 않고 백오프 일정을 검증한다.
 */
public class RetryPolicy {

    @FunctionalInterface
    public interface Sleeper {
        void sleep(long millis);
    }

    private final int maxAttempts;
    private final long baseBackoffMillis;
    private final Sleeper sleeper;

    public RetryPolicy(int maxAttempts, long baseBackoffMillis, Sleeper sleeper) {
        this.maxAttempts = maxAttempts;
        this.baseBackoffMillis = baseBackoffMillis;
        this.sleeper = sleeper;
    }

    public <T> T execute(Supplier<T> call) {
        int attempt = 0;
        while (true) {
            attempt++;
            try {
                return call.get();
            } catch (TransientApiException e) {
                if (attempt >= maxAttempts) {
                    throw e;
                }
                sleeper.sleep(backoffMillis(attempt));
            }
            // 그 밖의 예외는 여기서 잡지 않는다 -> 즉시 전파.
        }
    }

    private long backoffMillis(int attempt) {
        return baseBackoffMillis * (1L << (attempt - 1)); // base, base*2, base*4, ... (지수 증가)
    }
}
