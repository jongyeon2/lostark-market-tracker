package com.lostark.tracker.coupon.repository;

import com.lostark.tracker.coupon.domain.Coupon;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

/**
 * 관리자가 등록한 {@code coupon}의 읽기/쓰기(COUPON-01). 공개 조회는 만료되지 않은 쿠폰만 만료가 가까운 순으로
 * 제공하고, 관리자 목록은 만료된 쿠폰도 포함한다.
 */
public interface CouponRepository extends JpaRepository<Coupon, Long> {

    /**
     * 공개용 만료 전 쿠폰, 만료가 가까운 순. {@code GreaterThanEqual}이라 만료일 당일도 유효하다. {@code today}에
     * 만료되는 쿠폰은 그날이 끝날 때까지 반환된다(D-01, 호출자가 넘긴 KST 날짜로 판단).
     */
    List<Coupon> findByExpiresAtGreaterThanEqualOrderByExpiresAtAsc(LocalDate today);

    /** 모든 쿠폰, 만료가 가까운 순. 이미 만료된 쿠폰까지 포함하는 관리자 목록이다. */
    List<Coupon> findAllByOrderByExpiresAtAsc();
}
