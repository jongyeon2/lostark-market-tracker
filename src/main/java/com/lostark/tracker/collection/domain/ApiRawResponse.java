package com.lostark.tracker.collection.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;

/** 로스트아크 API 호출 하나의 응답 원본(V13). 30일 뒤 지운다. */
@Entity
@Table(name = "api_raw_response")
public class ApiRawResponse {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "called_at", nullable = false)
    private OffsetDateTime calledAt;

    @Column(name = "endpoint", nullable = false, length = 100)
    private String endpoint;

    /** 무엇을 물었는지(검색은 "카테고리:품목명", 상세는 품목 Id). 인자가 없는 호출이면 null. */
    @Column(name = "request_key", length = 400)
    private String requestKey;

    /** 응답을 받지 못했으면 null. */
    @Column(name = "http_status")
    private Integer httpStatus;

    /** JSON 문자열. 응답이 비었거나 받지 못했으면 null. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload")
    private String payload;

    /** 시세 수집 호출이 아니면(백필·소식) null. */
    @Column(name = "collection_run_id")
    private Long collectionRunId;

    protected ApiRawResponse() {
    }

    public ApiRawResponse(OffsetDateTime calledAt, String endpoint, String requestKey, Integer httpStatus,
                          String payload, Long collectionRunId) {
        this.calledAt = calledAt;
        this.endpoint = endpoint;
        this.requestKey = requestKey;
        this.httpStatus = httpStatus;
        this.payload = payload;
        this.collectionRunId = collectionRunId;
    }

    public OffsetDateTime getCalledAt() {
        return calledAt;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public String getPayload() {
        return payload;
    }

    public Long getCollectionRunId() {
        return collectionRunId;
    }
}
