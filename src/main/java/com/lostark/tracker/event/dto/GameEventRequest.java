package com.lostark.tracker.event.dto;

import com.lostark.tracker.event.domain.EventType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

/**
 * 게임 이벤트 생성({@code POST})과 전체 교체({@code PUT})의 요청 본문(D-06). {@code GameEvent} 엔티티 대신 바인딩해
 * 본문에서 {@code id}/{@code createdAt}/{@code updatedAt}을 mass-assign할 수 없게 한다(D-07, D-10). 핵심 세 필드는
 * 필수이고 {@code @Valid} 위반은 공통 오류 계약의 400을 반환한다. {@code description}은 선택값이다.
 */
public record GameEventRequest(
        @NotNull EventType eventType,
        @NotBlank String title,
        @NotNull OffsetDateTime occurredAt,
        String description
) {
}