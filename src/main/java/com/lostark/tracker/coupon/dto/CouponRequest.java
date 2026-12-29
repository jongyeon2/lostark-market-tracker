package com.lostark.tracker.coupon.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * 쿠폰 생성({@code POST})과 전체 교체({@code PUT})의 요청 본문(COUPON-01).
 * {@link com.lostark.tracker.coupon.domain.Coupon} 엔티티 대신 바인딩해 본문에서
 * {@code id}/{@code createdAt}/{@code updatedAt}을 mass-assign할 수 없게 한다. {@code @Valid} 위반은 공통 오류
 * 계약의 400을 반환한다. 날짜는 날짜만 담는 {@link LocalDate}이며(D-01) {@code "YYYY-MM-DD"} JSON 문자열에서
 * 역직렬화한다.
 *
 * <p>{@code startsAt}은 선택값이다(V8). 관리자가 시작일을 모르는 쿠폰은 날짜를 지어내지 않고 시작일 없이 등록하며
 * "~ 만료일"로 표시된다. 나머지는 모두 필수다.
 */
public record CouponRequest(
        @NotBlank String code,
        @NotBlank String reward,
        LocalDate startsAt,
        @NotNull LocalDate expiresAt
) {

    /**
     * 기간의 순서 — 시작일이 만료일보다 늦으면 쿠폰이 아니라 오타다. 패널은 두 날짜를 범위로 표시하므로, 엉뚱한
     * 값을 보여 주는 대신 경계에서 분명하게 실패시킨다(400). 한쪽이라도 없으면 검사하지 않는다. null
     * {@code startsAt}은 정상이고, null {@code expiresAt}은 이미 {@code @NotNull}이 보고할 오류다.
     */
    @JsonIgnore
    @AssertTrue(message = "startsAt must not be after expiresAt")
    public boolean isPeriodOrdered() {
        return startsAt == null || expiresAt == null || !startsAt.isAfter(expiresAt);
    }
}
