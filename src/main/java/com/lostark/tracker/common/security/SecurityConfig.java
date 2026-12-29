package com.lostark.tracker.common.security;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 공유 비밀값 하나로 된 보안 계층(D-01, D-02). {@code spring-boot-starter-security}를 추가하면 기본으로 모든
 * 엔드포인트가 잠기므로, Phase 1~3의 공개 읽기 경로(GET {@code /api/items/**}, {@code /api/health/**})와
 * {@code /actuator/**}를 명시적으로 permitAll한다. {@code /api/admin/**}만 {@code .authenticated()}이고,
 * {@code anyRequest()}는 permitAll로 두어 다른 경로에 영향이 없게 한다(Core Value 파이프라인은 관리자 비밀값에
 * 의존하지 않는다). 헤더로 인증하는 JSON API이므로 CSRF는 끄고 세션은 STATELESS로 둔다. 직접 구현한
 * {@link AdminSecretFilter}가 SecurityContext를 채우고, {@link AdminAuthenticationEntryPoint}가 401 JSON 계약을
 * 내보낸다.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, AdminSecretFilter adminSecretFilter,
                                    AdminAuthenticationEntryPoint entryPoint) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/items/**", "/api/health/**").permitAll()
                        .requestMatchers("/actuator/**").permitAll()
                        .requestMatchers("/api/admin/**").authenticated()
                        .anyRequest().permitAll())
                .exceptionHandling(ex -> ex.authenticationEntryPoint(entryPoint))
                .addFilterBefore(adminSecretFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /**
     * 그냥 두면 Boot가 {@code @Component}인 {@link AdminSecretFilter}를 (보안 체인 밖의) 일반 서블릿 필터로도 자동
     * 등록한다. 그 등록을 꺼서 {@code addFilterBefore}가 배치한 보안 체인 안에서만 실행되게 한다.
     */
    @Bean
    FilterRegistrationBean<AdminSecretFilter> adminSecretFilterRegistration(AdminSecretFilter filter) {
        FilterRegistrationBean<AdminSecretFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}