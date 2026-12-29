package com.lostark.tracker.coupon.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * 관리자가 등록한 쿠폰(코드 + 보상 + 기간). {@link com.lostark.tracker.event.domain.GameEvent}의 형태를 따라 관리자
 * CRUD와 공개 조회가 같은 패턴을 재사용한다(COUPON-01). {@code expiresAt}은 날짜만 담는 {@link LocalDate}이며(D-01)
 * 시각·시간대 변환이 없다. 유효 여부는 서버의 KST 날짜로 판단하므로 만료일 당일은 끝까지(23:59 KST) 유효하다.
 * {@code code}에는 유니크 제약이 없어(D-04) 같은 코드를 자유롭게 다시 등록할 수 있다.
 *
 * <p>{@code startsAt}은 NULL을 허용한다(V8). 컬럼이 생기기 전에 등록된 쿠폰에는 시작일이 없고, 지어내면 관리자가
 * 입력한 적 없는 값을 만드는 셈이다. null은 그저 "시작일 미상"을 뜻하며 패널은 대신 "~ 만료일"로 표시한다.
 * 순서({@code startsAt <= expiresAt})는 여기가 아니라 요청 경계에서 검증한다.
 */
@Entity
@Table(name = "coupon")
public class Coupon {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, length = 100)
    private String code;

    @Column(name = "reward", nullable = false, length = 300)
    private String reward;

    /** 시작일 — 의도적으로 NULL을 허용한다(V8). V8 이전 쿠폰은 시작일을 모르며, 절대 지어내지 않는다. */
    @Column(name = "starts_at")
    private LocalDate startsAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDate expiresAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Coupon() {
    }

    public Coupon(String code, String reward, LocalDate startsAt, LocalDate expiresAt) {
        this.code = code;
        this.reward = reward;
        this.startsAt = startsAt;
        this.expiresAt = expiresAt;
    }

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    /**
     * {@code PUT /api/admin/coupons/{id}}용 전체 교체: 변경 가능한 네 필드({@code code}, {@code reward},
     * {@code startsAt}, {@code expiresAt})를 덮어쓴다. {@code startsAt}이 null이면 시작일을 지운다. 부분 수정이
     * 아니라 전체 교체이기 때문이다. 타임스탬프 컬럼은 의도적으로 건드리지 않으며, {@code @PreUpdate}가 flush
     * 시점에 {@code updatedAt}을 찍는다. 타임스탬프 필드에는 setter가 없다.
     */
    public void replace(String code, String reward, LocalDate startsAt, LocalDate expiresAt) {
        this.code = code;
        this.reward = reward;
        this.startsAt = startsAt;
        this.expiresAt = expiresAt;
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getReward() {
        return reward;
    }

    public LocalDate getStartsAt() {
        return startsAt;
    }

    public LocalDate getExpiresAt() {
        return expiresAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
