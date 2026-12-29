package com.lostark.tracker.news.service;

import com.lostark.tracker.news.dto.NewsDtos.NewsEvent;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 소식 패널의 만료 이벤트 필터 뒤에 있는 진행중 판정 규칙을 고정한다(요청 4번).
 *
 * <p>{@code endDate}는 오프셋 없는 원본 ISO-8601 로컬(KST 벽시계) 문자열로 온다. 그래서
 * {@link NewsEvent#isOngoingAt(LocalDateTime)}은 KST 기준 "지금"을 파라미터로 받는다. {@code Instant} 기반 비교에서
 * 생길 9시간 오차를 여기서는 아예 만들 수 없고, 아래의 모든 사례는 실제 시각과 무관하다(고정된 날짜, 명시적인 now).
 *
 * <p>정직성 규칙: {@code endDate}가 없거나 해석할 수 없으면 이벤트를 유지한다. 판단할 수 없는 이벤트를 버리면 상시
 * 이벤트(종료일 없음)가 조용히 숨는다. 필터는 끝났다고 증명할 수 있는 이벤트만 없앤다.
 */
class NewsEventOngoingTest {

    private static final LocalDateTime NOW = LocalDateTime.parse("2026-07-15T10:00:00");

    private static NewsEvent endingAt(String endDate) {
        return new NewsEvent("이벤트", "https://lostark.game.onstove.com/e", "2026-07-01T06:00:00",
                endDate, "https://cdn-lostark.game.onstove.com/t.jpg");
    }

    @Test
    void endedEventIsNotOngoing() {
        // 7/8에 끝났는데 7/15 대시보드에 남아 있던 실제 운영 사례.
        assertThat(endingAt("2026-07-08T06:00:00").isOngoingAt(NOW)).isFalse();
    }

    @Test
    void futureEndDateIsOngoing() {
        assertThat(endingAt("2026-07-22T05:59:00").isOngoingAt(NOW)).isTrue();
    }

    @Test
    void endDateExactlyNowIsStillOngoing() {
        // 경계 포함. endDate가 과거가 되어야 이벤트가 끝난 것이다.
        assertThat(endingAt("2026-07-15T10:00:00").isOngoingAt(NOW)).isTrue();
    }

    @Test
    void nullOrBlankEndDateIsKept() {
        assertThat(endingAt(null).isOngoingAt(NOW)).isTrue();
        assertThat(endingAt("").isOngoingAt(NOW)).isTrue();
    }

    @Test
    void unparseableEndDateIsKept() {
        assertThat(endingAt("상시").isOngoingAt(NOW)).isTrue();
    }

    @Test
    void endDateIsReadAsKstWallClockNotUtc() {
        // "2026-07-15T06:00:00"은 06:00 KST이므로 10:00 KST에는 이미 지났다. (잘못) UTC로 읽으면 15:00 KST가 되어
        // 진행중으로 잘못 살아남는다.
        assertThat(endingAt("2026-07-15T06:00:00").isOngoingAt(NOW)).isFalse();
    }
}
