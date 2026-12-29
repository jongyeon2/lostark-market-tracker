package com.lostark.tracker.coupon.service;

import com.lostark.tracker.common.web.error.ResourceNotFoundException;
import com.lostark.tracker.coupon.domain.Coupon;
import com.lostark.tracker.coupon.dto.CouponRequest;
import com.lostark.tracker.coupon.repository.CouponRepository;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 쿠폰 관리자 쓰기/읽기 서비스(COUPON-01). {@link com.lostark.tracker.event.service.AdminEventService}와 같은
 * 구조다. {@code create}/{@code replace}는 엔티티를 통해 저장하므로 {@code created_at}/{@code updated_at}은
 * {@code @PrePersist}/{@code @PreUpdate}가 찍고 여기서는 절대 대입하지 않는다. {@code replace}는 변경 가능한 필드
 * 전체를 교체한다. {@code replace}/{@code delete}에서 id가 없으면 {@link ResourceNotFoundException} -> 404.
 * {@code list}는 만료된 쿠폰을 포함해 만료가 가까운 순으로 정렬한다.
 */
@Service
public class AdminCouponService {

    private final CouponRepository couponRepository;

    public AdminCouponService(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    public Coupon create(CouponRequest request) {
        return couponRepository.save(new Coupon(
                request.code(), request.reward(), request.startsAt(), request.expiresAt()));
    }

    public List<Coupon> list() {
        return couponRepository.findAllByOrderByExpiresAtAsc();
    }

    public Coupon replace(long id, CouponRequest request) {
        Coupon coupon = couponRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Coupon " + id + " not found"));
        coupon.replace(request.code(), request.reward(), request.startsAt(), request.expiresAt());
        return couponRepository.save(coupon);
    }

    public void delete(long id) {
        if (!couponRepository.existsById(id)) {
            throw new ResourceNotFoundException("Coupon " + id + " not found");
        }
        couponRepository.deleteById(id);
    }
}
