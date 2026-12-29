package com.lostark.tracker.lostark.ratelimit;

import com.lostark.tracker.lostark.error.RateLimitedApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.function.LongConsumer;

/**
 * 로스트아크 API 호출 한도를 누가 쓸 수 있는지 정하는 유일한 곳이다(architecture-v2.md D5).
 *
 * <ul>
 *   <li><b>수집이 먼저다.</b> 수집은 남은 토큰을 모두 쓸 수 있고, 나머지는 다음 수집이 쓸 몫을 남겨야 한다. 이 몫은
 *   수집이 가까워질 때만 늘어나므로({@code token_bucket.lua}) 평소에는 검색을 막지 않는다.</li>
 *   <li><b>429를 받으면 모두 멈춘다.</b> 로스트아크가 알려 준 시간까지 어떤 호출도 내보내지 않는다.</li>
 * </ul>
 *
 * 호출하는 쪽이 직접 부르지 않는다. {@code ApiCallGateInterceptor}가 모든 로스트아크 호출 앞에서 부르므로 재시도와
 * 소식 조회도 토큰을 낸다.
 */
public class ApiCallGate {

    /** 호출의 종류. 요청 속성 {@link #ATTRIBUTE}로 표시한다. */
    public enum Priority {
        /** 시세 수집. 기다리지 않는다. 못 받은 품목은 다음 틱이 다시 받는다. */
        COLLECT(false, 0),
        /** 이용자가 화면에서 기다리는 검색. 바로 거절하고 화면이 잠시 뒤 다시 시도한다. */
        USER_SEARCH(true, 0),
        /** 과거 일별 통계 채우기. */
        BACKFILL(true, 30),
        /** 공식 소식 조회. */
        NEWS(true, 30);

        public static final String ATTRIBUTE = Priority.class.getName();

        private final boolean keepsReserve;
        /** 토큰을 기다리는 최대 시간. 수집 틱과 같은 스케줄러 스레드에서 도는 작업이 있어 길게 잡지 않는다. */
        private final int maxWaitSeconds;

        Priority(boolean keepsReserve, int maxWaitSeconds) {
            this.keepsReserve = keepsReserve;
            this.maxWaitSeconds = maxWaitSeconds;
        }
    }

    private static final Logger log = LoggerFactory.getLogger(ApiCallGate.class);

    /** 429에 {@code Retry-After}가 없을 때 멈추는 시간. 한도를 세는 단위가 1분이다. */
    static final int DEFAULT_CLOSE_SECONDS = 60;
    /** 멈추는 시간의 상한. 헤더 값이 잘못 커도 수집이 틱 간격(10분)을 넘겨 멈추지 않는다. */
    static final int MAX_CLOSE_SECONDS = 300;

    private final RedisTokenBucket bucket;
    private final LongConsumer sleepMillis;

    public ApiCallGate(RedisTokenBucket bucket, LongConsumer sleepMillis) {
        this.bucket = bucket;
        this.sleepMillis = sleepMillis;
    }

    /**
     * 토큰 하나를 쓴다. 종류에 따라 잠시 기다릴 수 있다.
     *
     * @throws RateLimitedApiException 지금은 호출할 수 없음. 메시지는 이용자 화면에 그대로 나간다
     */
    public void acquire(Priority priority) {
        for (int waited = 0; !bucket.tryAcquire(priority.keepsReserve); waited++) {
            if (waited >= priority.maxWaitSeconds) {
                throw new RateLimitedApiException("검색 요청이 많습니다. 잠시 후 다시 시도해 주세요.");
            }
            sleepMillis.accept(1000);
        }
    }

    /**
     * 로스트아크가 429로 답했을 때 부른다.
     *
     * @param retryAfterSeconds {@code Retry-After} 값. 없거나 해석할 수 없으면 null
     */
    public void closeAfterTooManyRequests(Integer retryAfterSeconds) {
        int seconds = retryAfterSeconds == null
                ? DEFAULT_CLOSE_SECONDS : Math.clamp(retryAfterSeconds, 0, MAX_CLOSE_SECONDS);
        log.warn("Lostark returned 429 — all calls paused for {}s", seconds);
        if (seconds > 0) {
            bucket.closeFor(Duration.ofSeconds(seconds));
        }
    }

    /** 수집을 마친 worker가 다음 수집이 언제 몇 번 호출할지 알린다. */
    public void reserveForNextCollection(int calls, Duration until) {
        bucket.reserveForNextCollection(calls, until);
    }
}
