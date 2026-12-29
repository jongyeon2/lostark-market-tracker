package com.lostark.tracker.lostark.error;

/**
 * 401/403. 치명적 인증 오류(잘못되거나 만료된 키). 호출자는 절대 재시도하지 않고, 새 외부 호출을 멈춘 뒤 틱을
 * 실패로 수렴시킨다(D-08). 메시지에 키를 절대 담지 않는다.
 */
public class AuthApiException extends LostarkApiException {

    public AuthApiException(String message) {
        super(message);
    }
}
