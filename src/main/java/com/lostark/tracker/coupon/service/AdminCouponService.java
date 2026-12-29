package com.lostark.tracker.coupon.service;

import com.lostark.tracker.common.web.error.ResourceNotFoundException;
import com.lostark.tracker.coupon.domain.Coupon;
import com.lostark.tracker.coupon.dto.CouponRequest;
import com.lostark.tracker.coupon.repository.CouponRepository;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Admin write/read service for coupons (COUPON-01), mirroring {@link com.lostark.tracker.event.service.AdminEventService}.
 * {@code create}/{@code replace} persist via the entity, so {@code created_at}/{@code updated_at} are
 * stamped by {@code @PrePersist}/{@code @PreUpdate} — never assigned here. {@code replace} is a FULL
 * replace of the three mutable fields. Missing ids on {@code replace}/{@code delete} raise
 * {@link ResourceNotFoundException} -> 404. {@code list} keeps expired coupons and sorts
 * soonest-expiry-first.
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
