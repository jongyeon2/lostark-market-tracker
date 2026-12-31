package com.lostark.tracker.event.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * 발생 시각이 하나인 게임 이벤트. 주간 업데이트는 공식 공지를 보고 자동으로 등록하고
 * ({@link com.lostark.tracker.event.service.UpdateEventRegistrar}), 나머지는 관리자가 직접 등록한다.
 */
@Entity
@Table(name = "game_event")
public class GameEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 40)
    private EventType eventType;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "description")
    private String description;

    /** 자동으로 등록한 이벤트의 근거가 된 공지 주소(V15). 관리자가 직접 등록했으면 null. */
    @Column(name = "source_url", length = 500)
    private String sourceUrl;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected GameEvent() {
    }

    public GameEvent(EventType eventType, String title, OffsetDateTime occurredAt, String description) {
        this.eventType = eventType;
        this.title = title;
        this.occurredAt = occurredAt;
        this.description = description;
    }

    /** 공식 공지를 보고 자동으로 등록하는 이벤트. */
    public static GameEvent fromNotice(EventType eventType, String title, OffsetDateTime occurredAt,
                                       String sourceUrl) {
        GameEvent event = new GameEvent(eventType, title, occurredAt, null);
        event.sourceUrl = sourceUrl;
        return event;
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
     * {@code PUT /api/admin/events/{id}}용 전체 교체(D-06): 변경 가능한 네 필드를 덮어쓰며 {@code occurredAt}도
     * 포함한다. 관리자가 잘못 입력한 시각을 고치면 Phase 3의 타임라인 겹침과 Phase 5의 이벤트 영향 기간의 기준점도
     * 함께 바뀐다. 타임스탬프 컬럼은 의도적으로 건드리지 않으며, {@code @PreUpdate}가 flush 시점에
     * {@code updatedAt}을 찍는다(D-07). 타임스탬프 필드에는 setter가 없다.
     */
    public void replace(EventType eventType, String title, OffsetDateTime occurredAt, String description) {
        this.eventType = eventType;
        this.title = title;
        this.occurredAt = occurredAt;
        this.description = description;
    }

    public Long getId() {
        return id;
    }

    public EventType getEventType() {
        return eventType;
    }

    public String getTitle() {
        return title;
    }

    public OffsetDateTime getOccurredAt() {
        return occurredAt;
    }

    public String getDescription() {
        return description;
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
