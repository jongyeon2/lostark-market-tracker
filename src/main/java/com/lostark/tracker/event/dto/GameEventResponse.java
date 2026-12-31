package com.lostark.tracker.event.dto;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;

import java.time.OffsetDateTime;

/**
 * 게임 이벤트 응답 본문. 변경 가능한 필드와 함께 엔티티가 찍은 {@code createdAt}/{@code updatedAt}(D-07)을 노출해,
 * 타임스탬프를 컨트롤러나 서비스가 아니라 엔티티가 설정했음을 호출자가 확인할 수 있다. 모든 시각은 UTC
 * ISO-8601({@code ...Z})이다.
 *
 * @param sourceUrl 자동으로 등록한 이벤트가 읽은 공지의 주소. 직접 등록한 이벤트는 null이다.
 */
public record GameEventResponse(
        Long id,
        EventType eventType,
        String title,
        OffsetDateTime occurredAt,
        String description,
        String sourceUrl,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static GameEventResponse from(GameEvent event) {
        return new GameEventResponse(
                event.getId(),
                event.getEventType(),
                event.getTitle(),
                event.getOccurredAt(),
                event.getDescription(),
                event.getSourceUrl(),
                event.getCreatedAt(),
                event.getUpdatedAt());
    }
}