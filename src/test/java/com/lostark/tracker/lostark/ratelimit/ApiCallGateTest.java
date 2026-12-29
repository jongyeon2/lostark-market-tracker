package com.lostark.tracker.lostark.ratelimit;

import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.lostark.ratelimit.ApiCallGate.Priority;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** 호출 종류마다 무엇을 남기고 얼마나 기다리는지, 429를 받으면 얼마나 멈추는지 검증한다(D5). */
class ApiCallGateTest {

    private final RedisTokenBucket bucket = mock(RedisTokenBucket.class);
    private final List<Long> sleeps = new ArrayList<>();
    private final ApiCallGate gate = new ApiCallGate(bucket, sleeps::add);

    @Test
    void onlyCollectionMayUseTheTokensKeptForTheNextCollection() {
        when(bucket.tryAcquire(anyBoolean())).thenReturn(true);

        gate.acquire(Priority.COLLECT);

        verify(bucket).tryAcquire(false);
        verifyNoMoreInteractions(bucket);
    }

    @ParameterizedTest
    @EnumSource(value = Priority.class, mode = EnumSource.Mode.EXCLUDE, names = "COLLECT")
    void everyoneElseKeepsTheTokensForTheNextCollection(Priority priority) {
        when(bucket.tryAcquire(anyBoolean())).thenReturn(true);

        gate.acquire(priority);

        verify(bucket).tryAcquire(true);
        verifyNoMoreInteractions(bucket);
    }

    @ParameterizedTest(name = "{0}은 최대 {1}초 기다린다")
    @CsvSource({"COLLECT, 0", "USER_SEARCH, 0", "BACKFILL, 30", "NEWS, 30"})
    void waitsOnlyWhereNobodyIsWaitingForTheAnswer(Priority priority, int maxWaitSeconds) {
        when(bucket.tryAcquire(anyBoolean())).thenReturn(false);

        assertThatThrownBy(() -> gate.acquire(priority)).isInstanceOf(RateLimitedApiException.class);

        assertThat(sleeps).hasSize(maxWaitSeconds).allMatch(millis -> millis == 1000);
    }

    @Test
    void stopsWaitingAsSoonAsATokenIsAvailable() {
        when(bucket.tryAcquire(true)).thenReturn(false, false, true);

        gate.acquire(Priority.BACKFILL);

        assertThat(sleeps).hasSize(2);
    }

    @ParameterizedTest(name = "Retry-After {0} -> {1}초 멈춤")
    @CsvSource({"30, 30", ", 60", "86400, 300"})
    void closesForAsLongAsTheApiAskedWithinTheLimit(Integer retryAfterSeconds, int closedSeconds) {
        gate.closeAfterTooManyRequests(retryAfterSeconds);

        verify(bucket).closeFor(Duration.ofSeconds(closedSeconds));
    }

    @ParameterizedTest
    @CsvSource({"0", "-5"})
    void staysOpenWhenTheApiAllowsAnImmediateRetry(int retryAfterSeconds) {
        gate.closeAfterTooManyRequests(retryAfterSeconds);

        verify(bucket, never()).closeFor(any());
    }
}
