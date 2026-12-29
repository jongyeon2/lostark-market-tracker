package com.lostark.tracker.support;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * 관리자 공유 비밀값 헤더용 테스트 헬퍼. 모든 관리자 통합 요청은 {@code X-Admin-Secret}을 보낸다. Wave 1(04-01)에는
 * Spring Security가 없어 헤더가 아무 효과 없이 요청이 컨트롤러까지 가고, Wave 2(04-02)에서는 같은 헤더가 게이트에서
 * 인증된다. 그래서 04-01의 IT는 전혀 고치지 않고도 게이트 이후에 그대로 통과한다. 모든 관리자 IT와 04-02 인증
 * 게이트 IT가 재사용한다.
 */
public final class AdminAuth {

    public static final String HEADER = "X-Admin-Secret";

    private AdminAuth() {
    }

    /** {@code body}를 JSON으로 담고 {@code X-Admin-Secret} 헤더를 붙인 {@link HttpEntity}. */
    public static <T> HttpEntity<T> entity(T body, String secret) {
        return new HttpEntity<>(body, headers(secret));
    }

    /** 본문 없이 {@code X-Admin-Secret} 헤더만 담은 {@link HttpEntity}(GET/DELETE). */
    public static HttpEntity<Void> entity(String secret) {
        return new HttpEntity<>(headers(secret));
    }

    private static HttpHeaders headers(String secret) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HEADER, secret);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }
}