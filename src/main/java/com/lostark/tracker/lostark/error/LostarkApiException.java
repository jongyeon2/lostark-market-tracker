package com.lostark.tracker.lostark.error;

/**
 * 로스트아크 거래소 API의 모든 타입별 실패의 상위 클래스. 구체 하위 클래스 네 개가 있어 수집기와 재시도
 * 계층(02-03)이 인증 오류, 호출 제한, 일시적 오류, 재시도 불가를 다르게 처리할 수 있다. 메시지에는 API 키나
 * Authorization 헤더를 절대 담지 않는다(D-08).
 */
public abstract class LostarkApiException extends RuntimeException {

    protected LostarkApiException(String message) {
        super(message);
    }

    protected LostarkApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
