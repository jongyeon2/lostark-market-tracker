package com.lostark.tracker.lostark.error;

/**
 * 호출 제한으로 답을 받지 못했다. 로스트아크가 429로 답했거나, 우리 쪽 {@code ApiCallGate}가 호출을 내보내지 않은
 * 경우다. 재시도하지 않는다. 언제 다시 호출할 수 있는지는 게이트가 알고 있다.
 */
public class RateLimitedApiException extends LostarkApiException {

    public RateLimitedApiException(String message) {
        super(message);
    }
}
