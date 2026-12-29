package com.lostark.tracker.coupon.controller;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.coupon.dto.CouponResponse;
import com.lostark.tracker.coupon.repository.CouponRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * 쿠폰 공개 조회 엔드포인트(COUPON-02/03). {@code GET /api/coupons}는 만료되지 않은 쿠폰만 만료가 가까운 순으로
 * 반환하고 만료된 쿠폰은 제외한다. {@link CouponRepository}를 직접 주입한다(조회 컨트롤러의 선례인
 * {@link com.lostark.tracker.item.controller.ItemController}와 같다). 유효 여부는 서버의 KST 날짜로 판단하므로 오늘
 * 만료되는 쿠폰도 그날이 끝날 때까지 보인다(D-01). SecurityConfig의 {@code anyRequest().permitAll()}로 공개되며
 * SecurityConfig는 바꾸지 않았다. 표시 개수 제한(≤6)은 대시보드의 책임이고(17.3-03), 이 엔드포인트는 유효한 쿠폰
 * 전체를 정렬해 반환한다.
 */
@RestController
@RunsOn(AppRole.API)
@RequestMapping("/api/coupons")
public class CouponController {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final CouponRepository couponRepository;

    public CouponController(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    @GetMapping
    public List<CouponResponse> list() {
        return couponRepository
                .findByExpiresAtGreaterThanEqualOrderByExpiresAtAsc(LocalDate.now(KST))
                .stream()
                .map(CouponResponse::from)
                .toList();
    }
}
