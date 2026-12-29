package com.lostark.tracker.coupon.dto;

import com.lostark.tracker.coupon.domain.Coupon;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 쿠폰 응답 본문. 변경 가능한 필드와 함께 엔티티가 찍은 {@code createdAt}/{@code updatedAt}을 노출해, 타임스탬프를
 * 컨트롤러나 서비스가 아니라 엔티티가 설정했음을 호출자가 확인할 수 있다. {@code startsAt}/{@code expiresAt}은
 * 날짜만 담은 {@code "YYYY-MM-DD"} 문자열로 직렬화되고(D-01), 두 시각은 UTC ISO-8601({@code ...Z})이다. null
 * {@code startsAt}은 시작일을 모른다는 뜻이며(V8) 클라이언트는 추측하지 않고 "~ 만료일"로 표시한다.
 */
public record CouponResponse(
        Long id,
        String code,
        String reward,
        LocalDate startsAt,
        LocalDate expiresAt,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static CouponResponse from(Coupon coupon) {
        return new CouponResponse(
                coupon.getId(),
                coupon.getCode(),
                coupon.getReward(),
                coupon.getStartsAt(),
                coupon.getExpiresAt(),
                coupon.getCreatedAt(),
                coupon.getUpdatedAt());
    }
}
