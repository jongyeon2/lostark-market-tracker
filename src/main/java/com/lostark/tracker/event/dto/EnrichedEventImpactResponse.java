package com.lostark.tracker.event.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 컨트롤러가 조립하는 이벤트 영향 응답: {@link EventImpactResponse}의
 * {@code itemId}/{@code window}/{@code events}에 품목의 정적 부가
 * 정보({@code iconUrl}/{@code itemGroup}/{@code roleGroup})를 최상위 메타데이터로 더한다.
 *
 * <p>이 래퍼는 {@code EventImpactService}나 {@code EventImpactResponse}를 건드리지 않고 조회 경로에 부가 정보를
 * 더하기 위해 있다(ITEM-04: 상관을 계산하는 두 클래스는 한 줄도 바꾸지 않는다). 컨트롤러는 서비스를 그대로 호출한
 * 뒤, findById로 읽은 부가 정보로 결과를 감싼다. {@code events} 목록은 그대로 전달한다.
 */
public record EnrichedEventImpactResponse(
        long itemId,
        int window,
        /** 종류 필터에 맞는, limit 적용 전의 이벤트 수. {@link EventImpactResponse#totalCount()} 참고. */
        long totalCount,
        /** 이 품목의 시세가 시작된 날짜. {@link EventImpactResponse} 참고. */
        LocalDate firstDataDate,
        String iconUrl,
        String itemGroup,
        String roleGroup,
        List<EventImpactItem> events
) {
}
