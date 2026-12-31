package com.lostark.tracker.visit.controller;

import com.lostark.tracker.support.AdminAuth;
import com.lostark.tracker.support.PostgresRedisContainers;
import com.lostark.tracker.visit.domain.DailyVisit;
import com.lostark.tracker.visit.dto.DailyVisitResponse;
import com.lostark.tracker.visit.repository.DailyVisitRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** 방문자 수를 세고 관리자에게만 보여 주는지 실제 PostgreSQL에서 확인한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class VisitControllerIT extends PostgresRedisContainers {

    private static final String CHROME = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36";

    @Autowired
    TestRestTemplate rest;
    @Autowired
    DailyVisitRepository dailyVisitRepository;

    @Value("${admin.api.secret:test-admin-secret}")
    String adminSecret;

    private LocalDate today;

    @BeforeEach
    void clean() {
        today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        dailyVisitRepository.deleteAll();
    }

    @Test
    void addsOneVisitorPerCall() {
        assertThat(visit(CHROME)).isEqualTo(HttpStatus.NO_CONTENT);
        visit(CHROME);

        assertThat(recent()).containsExactly(new DailyVisitResponse(today, 2));
    }

    @Test
    void countsVisitorsWhoArriveAtTheSameTime() {
        IntStream.range(0, 40).parallel().forEach(i -> visit(CHROME));

        assertThat(recent()).containsExactly(new DailyVisitResponse(today, 40));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)",
            "Mozilla/5.0 (compatible; Yeti/1.1; +https://naver.me/spd)",
            "Mozilla/5.0 (compatible; Daum/4.1; +http://cs.daum.net/faq/15/4118.html)",
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) HeadlessChrome/143.0.0.0 Safari/537.36",
            ""})
    void doesNotCountRobots(String userAgent) {
        assertThat(visit(userAgent)).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(recent()).isEmpty();
    }

    /** 앱 안의 브라우저로 들어온 사람. 이름에 daum이나 bot이 들어 있어도 로봇이 아니다. */
    @ParameterizedTest
    @ValueSource(strings = {
            "Mozilla/5.0 (Linux; Android 15; SM-S928N) AppleWebKit/537.36 Chrome/143.0.0.0 Mobile Safari/537.36 KAKAOTALK/25.9.0",
            "Mozilla/5.0 (Linux; Android 15; SM-S928N) AppleWebKit/537.36 Chrome/143.0.0.0 Mobile Safari/537.36 DaumApps/7.9.0",
            "Mozilla/5.0 (Linux; Android 14; CUBOT KINGKONG) AppleWebKit/537.36 Chrome/143.0.0.0 Mobile Safari/537.36"})
    void countsPeopleInsideApps(String userAgent) {
        visit(userAgent);

        assertThat(recent()).containsExactly(new DailyVisitResponse(today, 1));
    }

    @Test
    void showsTheLastFourteenDaysInOrder() {
        dailyVisitRepository.save(new DailyVisit(today.minusDays(14), 7));
        dailyVisitRepository.save(new DailyVisit(today, 3));
        dailyVisitRepository.save(new DailyVisit(today.minusDays(13), 5));

        assertThat(recent()).containsExactly(
                new DailyVisitResponse(today.minusDays(13), 5), new DailyVisitResponse(today, 3));
    }

    @Test
    void onlyTheAdminCanSeeTheNumbers() {
        assertThat(rest.getForEntity("/api/admin/visits", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private HttpStatus visit(String userAgent) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.USER_AGENT, userAgent);
        return HttpStatus.valueOf(rest.exchange(
                "/api/visits", HttpMethod.POST, new HttpEntity<>(headers), Void.class).getStatusCode().value());
    }

    private DailyVisitResponse[] recent() {
        return rest.exchange("/api/admin/visits", HttpMethod.GET, AdminAuth.entity(adminSecret),
                DailyVisitResponse[].class).getBody();
    }
}
