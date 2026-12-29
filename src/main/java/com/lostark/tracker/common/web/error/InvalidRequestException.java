package com.lostark.tracker.common.web.error;

/**
 * 의미상 잘못된 읽기 요청에 던진다. 주로 잘못된 기간({@code from > to} 또는 양수가 아닌 {@code window <= 0})이다.
 * {@link ApiExceptionHandler}가 404와 같은 {@code {timestamp,status,error,message}} 계약의 400으로 변환한다(D-10,
 * D-13). 메시지는 규칙을 설명하며(예: "from must be before to") 내부 상태나 비밀값은 절대 담지 않는다.
 */
public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
