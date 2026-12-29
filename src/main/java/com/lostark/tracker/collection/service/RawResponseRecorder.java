package com.lostark.tracker.collection.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import com.lostark.tracker.collection.config.CollectionConfig;
import com.lostark.tracker.collection.domain.ApiRawResponse;
import com.lostark.tracker.collection.repository.ApiRawResponseRepository;
import com.lostark.tracker.lostark.client.RawResponseSink;
import com.lostark.tracker.lostark.client.RecordedCall;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;

/**
 * 응답 원본을 {@code api_raw_response}에 저장한다(architecture-v2.md D2).
 *
 * <p><b>Fail-open:</b> 전용 스레드 하나가 뒤에서 저장하므로 DB가 느려도 시세 호출이 기다리지 않는다. 저장이 밀리거나
 * 실패하면 그 원본만 버린다.
 */
@Service
public class RawResponseRecorder implements RawResponseSink {

    private static final Logger log = LoggerFactory.getLogger(RawResponseRecorder.class);

    /** JSON이 아닌 본문(점검 안내 HTML 등)은 무엇이 왔는지 알아볼 만큼만 남긴다. */
    static final int MAX_NON_JSON_CHARS = 2_000;

    private static final ObjectMapper STRICT_JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private final ApiRawResponseRepository repository;

    public RawResponseRecorder(ApiRawResponseRepository repository) {
        this.repository = repository;
    }

    @Override
    @Async(CollectionConfig.RAW_RESPONSE_EXECUTOR)
    public void store(RecordedCall call, OffsetDateTime calledAt, Integer httpStatus, byte[] body) {
        try {
            repository.save(new ApiRawResponse(calledAt, call.endpoint(), call.requestKey(), httpStatus,
                    toJson(body), call.collectionRunId()));
        } catch (RuntimeException e) {
            log.warn("raw response not saved for {} ({})", call.endpoint(), e.getClass().getSimpleName());
        }
    }

    /** jsonb 컬럼에는 올바른 JSON만 들어가므로, JSON이 아닌 본문은 JSON 문자열로 감싼다. */
    static String toJson(byte[] body) {
        if (body == null) {
            return null;
        }
        String text = new String(body, StandardCharsets.UTF_8);
        if (text.isBlank()) {
            return null;
        }
        try {
            STRICT_JSON.readTree(text);
            return text;
        } catch (JsonProcessingException notJson) {
            return TextNode.valueOf(text.substring(0, Math.min(text.length(), MAX_NON_JSON_CHARS))).toString();
        }
    }
}
