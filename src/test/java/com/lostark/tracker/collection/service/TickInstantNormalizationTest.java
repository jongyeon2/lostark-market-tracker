package com.lostark.tracker.collection.service;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 틱으로 정규화하는 collected_at 규칙(D-15)을 증명한다. 실행의 collected_at은 UTC 실행 시작 시각을 분 단위로 절삭한
 * 값이므로, 한 틱의 모든 스냅샷이 이를 공유하고 같은 분 안에서 재시도된 틱은 멱등하게 충돌한다.
 */
class TickInstantNormalizationTest {

    @Test
    void truncatesToTheMinuteSoSameMinuteInstantsShareCollectedAt() {
        OffsetDateTime early = OffsetDateTime.parse("2026-06-22T09:15:10.500Z");
        OffsetDateTime late = OffsetDateTime.parse("2026-06-22T09:15:55.999Z");

        OffsetDateTime na = PriceCollector.normalizeCollectedAt(early);
        OffsetDateTime nb = PriceCollector.normalizeCollectedAt(late);

        assertThat(na).isEqualTo(nb);
        assertThat(na).isEqualTo(OffsetDateTime.parse("2026-06-22T09:15:00Z"));
    }

    @Test
    void normalizesToUtcRegardlessOfInputOffset() {
        OffsetDateTime kst = OffsetDateTime.parse("2026-06-22T18:15:30+09:00"); // == 09:15:30Z

        OffsetDateTime n = PriceCollector.normalizeCollectedAt(kst);

        assertThat(n).isEqualTo(OffsetDateTime.parse("2026-06-22T09:15:00Z"));
        assertThat(n.getOffset()).isEqualTo(ZoneOffset.UTC);
    }
}
