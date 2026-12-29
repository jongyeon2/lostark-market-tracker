package com.lostark.tracker.coupon.controller;

import com.lostark.tracker.coupon.domain.Coupon;
import com.lostark.tracker.coupon.dto.CouponResponse;
import com.lostark.tracker.coupon.repository.CouponRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testcontainers(Postgres + Redis)에서 쿠폰 공개 조회 필터를 검증한다(COUPON-02/03). 서버의 KST 날짜를 기준으로
 * 유효한 쿠폰 두 개(오늘 만료, 오늘+10일 만료)와 만료된 쿠폰 하나(어제)를 넣고, {@code GET /api/coupons}가 유효한
 * 두 개만 만료가 가까운 순으로 반환하고 만료된 것은 제외하는지 확인한다. 만료일 당일은 유효하다. 오늘 만료되는
 * 쿠폰은 그날이 끝날 때까지 제공된다(D-01). 비밀값이 필요 없고(공개 API) 실제 API도 호출하지 않는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class CouponControllerIT extends PostgresRedisContainers {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    @Autowired
    TestRestTemplate rest;
    @Autowired
    CouponRepository couponRepository;

    @BeforeEach
    void clean() {
        couponRepository.deleteAll();
    }

    @Test
    void publicListReturnsOnlyUnexpiredSoonestFirst() {
        LocalDate today = LocalDate.now(KST);
        // 만료일 당일은 아직 유효하다(D-01): 오늘은 포함, 어제는 제외.
        couponRepository.save(new Coupon("VALID-TODAY", "오늘 만료", null, today));
        couponRepository.save(new Coupon("VALID-LATER", "10일 후 만료", today.minusDays(3), today.plusDays(10)));
        couponRepository.save(new Coupon("EXPIRED", "어제 만료", null, today.minusDays(1)));

        ResponseEntity<CouponResponse[]> resp =
                rest.getForEntity("/api/coupons", CouponResponse[].class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        // 유효한 쿠폰 두 개만, 만료가 가까운 순([오늘, 오늘+10]).
        assertThat(resp.getBody())
                .extracting(CouponResponse::expiresAt)
                .containsExactly(today, today.plusDays(10));
        // 만료된 쿠폰은 나오면 안 된다.
        assertThat(resp.getBody())
                .extracting(CouponResponse::code)
                .doesNotContain("EXPIRED");
    }
}
