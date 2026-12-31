package com.lostark.tracker.collection.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 시세가 안 들어오는 품목의 목록.
 *
 * @param collectedAt 어느 수집을 보고 만든 목록인지. 수집이 멈추면 이 시각도 멈춘다. 품목별 기록이 아직 없으면 null.
 */
public record MissingPricesResponse(OffsetDateTime collectedAt, List<MissingPriceResponse> items) {
}
