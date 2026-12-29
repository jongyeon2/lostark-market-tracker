package com.lostark.tracker.lostark.error;

/**
 * 429. 호출 제한. 파싱한 {@code Retry-After} 값(초, 헤더가 없으면 null)을 담아, 재시도 계층(02-03)이 지수
 * 백오프보다 먼저 이 값을 따를 수 있게 한다(D-09).
 */
public class RateLimitedApiException extends LostarkApiException {

    private final Integer retryAfterSeconds;

    public RateLimitedApiException(String message, Integer retryAfterSeconds) {
        super(message);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /** Retry-After(초). 헤더가 없거나 해석할 수 없으면 {@code null}. */
    public Integer getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
