package com.lostark.tracker.lostark.error;

/**
 * 5xx 또는 I/O / 읽기 타임아웃. 일시적 오류다. 재시도 계층(02-03)이 시도 상한까지 지수 백오프로 재시도하고, 모두
 * 소진하면 이 품목만 실패한다(D-10).
 */
public class TransientApiException extends LostarkApiException {

    public TransientApiException(String message) {
        super(message);
    }

    public TransientApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
