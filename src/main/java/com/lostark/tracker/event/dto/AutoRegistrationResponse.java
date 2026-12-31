package com.lostark.tracker.event.dto;

import java.time.Instant;

/** 이벤트 자동 등록의 상태. {@code lastCheckedAt}은 공지 목록을 마지막으로 읽은 시각이고, 기록이 없으면 null이다. */
public record AutoRegistrationResponse(Instant lastCheckedAt) {
}
