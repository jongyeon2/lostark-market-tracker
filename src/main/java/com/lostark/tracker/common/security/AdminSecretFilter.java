package com.lostark.tracker.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * {@code /api/admin/**}용으로 직접 구현한 공유 비밀값 게이트(D-01). 관리자 경로이면 {@code X-Admin-Secret} 헤더를
 * 읽어 환경 변수의 비밀값과 상수 시간으로 비교한다(UTF-8 바이트에 대한 {@link MessageDigest#isEqual}). 일치하면
 * {@link SecurityContextHolder}에 인증된 토큰을 넣어 {@code .authenticated()}를 통과시키고, 아니면 컨텍스트를 비워
 * 두어 {@link AdminAuthenticationEntryPoint}가 401을 만들게 한다. 설정된 비밀값이 비어 있으면 절대 인증하지
 * 않는다(fail closed). 헤더와 비밀값은 로그나 응답에 절대 남기지 않는다. 공유 비밀값 하나, 계층 하나로 끝낸다. HTTP
 * Basic이나 사용자/역할 모델은 없다(v2).
 */
@Component
public class AdminSecretFilter extends OncePerRequestFilter {

    private static final String ADMIN_PATH_PREFIX = "/api/admin/";
    private static final String HEADER = "X-Admin-Secret";

    private final String configuredSecret;

    public AdminSecretFilter(@Value("${admin.api.secret:}") String configuredSecret) {
        this.configuredSecret = configuredSecret;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (request.getRequestURI().startsWith(ADMIN_PATH_PREFIX) && isValid(request.getHeader(HEADER))) {
            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    "admin", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }
        // 항상 다음으로 넘긴다. 관리자 경로의 401은 인가 단계와 entry point가 결정한다.
        filterChain.doFilter(request, response);
    }

    /** 상수 시간 비교. 설정된 비밀값이 비어 있거나 헤더가 없으면 절대 인증하지 않는다. */
    private boolean isValid(String presented) {
        if (!StringUtils.hasText(configuredSecret) || presented == null) {
            return false;
        }
        return MessageDigest.isEqual(
                presented.getBytes(StandardCharsets.UTF_8),
                configuredSecret.getBytes(StandardCharsets.UTF_8));
    }
}
