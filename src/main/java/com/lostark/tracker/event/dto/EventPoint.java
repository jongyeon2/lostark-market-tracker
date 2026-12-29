package com.lostark.tracker.event.dto;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;

import java.time.OffsetDateTime;

/**
 * 차트에 겹쳐 그리는 이벤트 마커 하나: {@code occurredAt}(UTC ISO-8601, D-11) + {@code eventType} + {@code title}.
 * 타임라인의 {@code events} 배열은 {@code snapshots}와 독립적이라, 다운샘플링(03-03)이 가격 선을 줄여도 이벤트
 * 마커는 그대로다(D-04 직교성).
 */
public record EventPoint(
        OffsetDateTime occurredAt,
        EventType eventType,
        String title
) {
    public static EventPoint from(GameEvent event) {
        return new EventPoint(event.getOccurredAt(), event.getEventType(), event.getTitle());
    }
}
