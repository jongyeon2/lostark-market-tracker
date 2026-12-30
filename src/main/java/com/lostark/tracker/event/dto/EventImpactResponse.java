package com.lostark.tracker.event.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 이벤트 영향 조회 응답(IMPACT-01, D-07): 요청을 그대로 되돌려 준 값({@code itemId} + {@code window} 시간)과,
 * 요청한 {@code occurred_at} 순서의 이벤트별 {@code events} 목록. {@code game_event}는 전역이므로 필터에 맞는 모든
 * 이벤트를 조회 품목에 대해 평가한다. 품목은 있는데 맞는 이벤트가 없으면 404가 아니라 빈 {@code events} 배열을 담은
 * 200이다.
 *
 * <p>{@code totalCount}는 {@code limit} 적용 전, 종류 필터에 맞은 이벤트 수이며 {@code events.size()}가 아니다.
 * 클라이언트가 "전체 N건 중 M건"을 정확히 말하고 더 보기로 가져올 것이 남았는지 알려면 이 구분이 필요하다. 반환한
 * 개수만 알려 주면 결과가 잘렸다는 사실이 조용히 숨는다.
 *
 * <p>{@code firstDataDate}는 이 품목의 시세가 시작된 날짜(한국 시간)다. 그날까지의 이벤트는 대부분 비교할 이전 가격이
 * 없어 {@code events}와 {@code totalCount}에 들어 있지 않다. 시세가 한 번도 없었으면 null이고, 이때는 이벤트를 빼지 않는다.
 */
public record EventImpactResponse(
        long itemId,
        int window,
        long totalCount,
        LocalDate firstDataDate,
        List<EventImpactItem> events
) {
}
