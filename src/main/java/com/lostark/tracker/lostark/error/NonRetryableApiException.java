package com.lostark.tracker.lostark.error;

/**
 * 그 밖의 4xx(예: 400/404. 401/403/429 제외). 요청이나 매칭의 문제다. 재시도하지 않고, 스냅샷을 쓰지 않은 채 그
 * 품목을 건너뛴다(skip-light, D-11).
 */
public class NonRetryableApiException extends LostarkApiException {

    public NonRetryableApiException(String message) {
        super(message);
    }
}
