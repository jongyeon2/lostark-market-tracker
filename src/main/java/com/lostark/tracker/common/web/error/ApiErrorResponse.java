package com.lostark.tracker.common.web.error;

import java.time.OffsetDateTime;

/**
 * 일관된 4xx 오류 본문 형태(D-10): {@code {timestamp, status, error, message}}. 직접 만든
 * {@code @RestControllerAdvice}가 생성하므로 모든 클라이언트 오류를 하나의 안정된 계약으로 검증할 수 있다.
 * {@code timestamp}는 API의 다른 시각과 마찬가지로 UTC ISO-8601({@code ...Z}, D-11)이고, {@code message}에는
 * 비밀값을 절대 담지 않는다.
 */
public record ApiErrorResponse(
        OffsetDateTime timestamp,
        int status,
        String error,
        String message
) {
}
