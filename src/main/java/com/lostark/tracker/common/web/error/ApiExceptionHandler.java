package com.lostark.tracker.common.web.error;

import com.lostark.tracker.lostark.error.LostarkApiException;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.stream.Collectors;

/**
 * 읽기 API의 전역 오류 계약(D-10). 도메인 예외를 일관된 {@link ApiErrorResponse} JSON
 * {@code {timestamp, status, error, message}}으로 변환해, 모든 4xx 응답이 같은 형태이고 검증하기 쉽게 한다.
 *
 * <ul>
 *   <li>404 — {@link ItemNotFoundException} (품목 없음 / 아직 가격 없음) [03-01].</li>
 *   <li>400 — {@link InvalidRequestException} (잘못된 기간)과 형식 오류·누락된 요청 파라미터 (해석할 수 없는
 *   {@code from}/{@code to}) [03-03] (D-13).</li>
 * </ul>
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ItemNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleItemNotFound(ItemNotFoundException ex) {
        return error(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    /** 관리자 계층의 일반화된 404(PUT/DELETE 대상 이벤트·품목 없음). D-09 계약이다. */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleResourceNotFound(ResourceNotFoundException ex) {
        return error(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidRequest(InvalidRequestException ex) {
        return error(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /** 이미 활성 상태인 고유 리소스를 관리자가 다시 생성(external_item_id 중복) -> 409 (D-05). */
    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicate(DuplicateResourceException ex) {
        return error(HttpStatus.CONFLICT, ex.getMessage());
    }

    /**
     * 관리자 쓰기 API의 {@code @Valid} 본문 위반(빈 title, null event_type / occurred_at, 빈 externalItemId /
     * displayName)을 공통 계약의 400으로 모은다(D-10). 메시지는 문제가 된 필드를 이어 붙이며("필드: 사유") 비밀값은
     * 절대 담지 않는다.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .collect(Collectors.joining(", "));
        if (message.isBlank()) {
            message = "Validation failed";
        }
        return error(HttpStatus.BAD_REQUEST, message);
    }

    /** 날짜로 해석할 수 없는 {@code from}/{@code to}는 500이 아니라 400이다. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return error(HttpStatus.BAD_REQUEST, "Invalid value for parameter '" + ex.getName() + "'");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingParam(MissingServletRequestParameterException ex) {
        return error(HttpStatus.BAD_REQUEST, "Missing required parameter '" + ex.getParameterName() + "'");
    }

    /**
     * 거래소 검색 읽기 경로(아바타·모험의 서)는 요청 시점에 로스트아크를 호출하므로 업스트림 실패가 컨트롤러까지
     * 올라온다(반면 수집기는 내부에서 흡수한다). 공용 버킷 제한이나 실제 429는 호출한 쪽의 문구를 그대로 담아
     * 429로, 그 밖의 업스트림 오류(인증/5xx/I-O/4xx)는 502로 응답한다. 클라이언트 요청이 아니라 업스트림에 닿지
     * 못한 문제이기 때문이다. 메시지에는 키나 비밀값을 절대 담지 않는다(D-08).
     */
    @ExceptionHandler(RateLimitedApiException.class)
    public ResponseEntity<ApiErrorResponse> handleRateLimited(RateLimitedApiException ex) {
        return error(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
    }

    @ExceptionHandler(LostarkApiException.class)
    public ResponseEntity<ApiErrorResponse> handleUpstream(LostarkApiException ex) {
        return error(HttpStatus.BAD_GATEWAY, "로스트아크 API에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    }

    private ResponseEntity<ApiErrorResponse> error(HttpStatus status, String message) {
        ApiErrorResponse body = new ApiErrorResponse(
                OffsetDateTime.now(ZoneOffset.UTC),
                status.value(),
                status.getReasonPhrase(),
                message);
        return ResponseEntity.status(status).body(body);
    }
}
