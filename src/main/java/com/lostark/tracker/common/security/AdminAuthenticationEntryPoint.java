package com.lostark.tracker.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lostark.tracker.common.web.error.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * 인증되지 않은 {@code /api/admin/**} 요청에 403이 아닌 401 본문을 직접 내보낸다. 보안 필터 체인은
 * DispatcherServlet보다 먼저 실행되어 {@code @RestControllerAdvice}({@code ApiExceptionHandler})가 잡을 수 없기
 * 때문이다(D-02). 본문은 다른 모든 4xx와 같은 {@code {timestamp,status,error,message}} {@link ApiErrorResponse}
 * 형태이며, Spring이 제공하는 {@link ObjectMapper}로 직렬화한다(JavaTimeModule -> UTC ISO-8601). 메시지는 일반적인
 * 문구만 쓰고, 비밀값이나 헤더 값은 절대 응답이나 로그에 남기지 않는다.
 */
@Component
public class AdminAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    public AdminAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiErrorResponse body = new ApiErrorResponse(
                OffsetDateTime.now(ZoneOffset.UTC),
                HttpServletResponse.SC_UNAUTHORIZED,
                "Unauthorized",
                "Missing or invalid admin secret");
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
