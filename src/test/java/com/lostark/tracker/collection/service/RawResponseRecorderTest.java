package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.repository.ApiRawResponseRepository;
import com.lostark.tracker.lostark.client.RecordedCall;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 원본 저장의 fail-open과 본문 변환 규칙. DB가 필요 없는 부분만 본다(실제 저장은 {@link RawResponseRecordingIT}). */
class RawResponseRecorderTest {

    @Test
    void aFailedSaveIsNotThrown() {
        ApiRawResponseRepository broken = mock(ApiRawResponseRepository.class);
        when(broken.save(any())).thenThrow(new DataAccessResourceFailureException("disk full"));

        assertThatCode(() -> new RawResponseRecorder(broken).store(
                new RecordedCall("GET /news/events", null, null), OffsetDateTime.now(), 200, bytes("[]")))
                .doesNotThrowAnyException();
        verify(broken).save(any());
    }

    @Test
    void keepsJsonAsIsAndWrapsAnythingElse() {
        assertThat(RawResponseRecorder.toJson(bytes("{\"Items\": []}"))).isEqualTo("{\"Items\": []}");
        assertThat(RawResponseRecorder.toJson(bytes("{\"Items\":["))).isEqualTo("\"{\\\"Items\\\":[\"");
        assertThat(RawResponseRecorder.toJson(bytes("503 Service Unavailable")))
                .isEqualTo("\"503 Service Unavailable\"");
        assertThat(RawResponseRecorder.toJson(bytes("x".repeat(5_000))))
                .hasSize(RawResponseRecorder.MAX_NON_JSON_CHARS + 2);
        assertThat(RawResponseRecorder.toJson(bytes(""))).isNull();
        assertThat(RawResponseRecorder.toJson(null)).isNull();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
