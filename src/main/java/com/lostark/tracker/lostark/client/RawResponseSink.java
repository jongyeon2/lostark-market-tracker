package com.lostark.tracker.lostark.client;

import java.time.OffsetDateTime;

/** 응답 원본을 받아 저장하는 쪽. API 클라이언트가 저장 방법(수집 도메인)을 모르도록 여기에 인터페이스만 둔다. */
public interface RawResponseSink {

    /**
     * @param httpStatus 응답을 받지 못했으면 null
     * @param body       본문을 끝까지 읽지 못했으면 null
     */
    void store(RecordedCall call, OffsetDateTime calledAt, Integer httpStatus, byte[] body);
}
