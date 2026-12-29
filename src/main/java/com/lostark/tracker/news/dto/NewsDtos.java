package com.lostark.tracker.news.dto;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 소식 조회 DTO(D-02). 대시보드 소식 패널(17.2-03)이 쓰는 {@code GET /api/news} 계약이다. 필드는
 * {@code 17.2-NEWS-SPIKE-FINDINGS.md}에서 실측해 확정한 로스트아크 {@code /news} 스키마를 옮긴 것이다(D-05).
 * 이벤트는 제목/링크/기간(시작~종료)/썸네일, 공지는 제목/링크/날짜/종류를 담는다. 모든 필드는 문자열이다. 날짜는
 * 원본의 ISO-8601 로컬 문자열(오프셋 없음)을 그대로 넘기므로 표시 형식은 프론트가 정한다. 이 record들은
 * 클라이언트에 camelCase로 직렬화되고(Spring 기본 매퍼), 로스트아크에서 들어오는 PascalCase 매핑은
 * {@link com.lostark.tracker.news.client.LostarkNewsClient}에 있다.
 *
 * <p>공개 메타데이터만 담는다. 가격, 키, 계정 데이터는 이 DTO를 절대 거치지 않는다(D-06).
 */
public final class NewsDtos {

    private NewsDtos() {
    }

    /** 게임 이벤트 하나. {@code endDate}가 종료임박 정렬 키다(D-04). 공개 메타데이터만 담는다. */
    public record NewsEvent(String title, String link, String startDate, String endDate, String thumbnail) {

        /**
         * {@code nowKst} 시점에 이벤트가 아직 진행 중인지 여부. 폴링 시점
         * 필터({@link com.lostark.tracker.news.client.LostarkNewsClient#fetchEvents()})와 서빙 시점
         * 필터({@link com.lostark.tracker.news.service.NewsService#getLatest()})가 함께 쓰는 진행중 판정이라, 두
         * 경로의 판단이 어긋날 수 없다.
         *
         * <p>{@code nowKst}를 {@code LocalDateTime.now()}로 구하지 않고 파라미터로 받는 이유는, {@code endDate}가
         * 오프셋 없는 KST 벽시계 문자열({@code "2026-07-08T06:00:00"})이기 때문이다. UTC 시각과 비교하면 판정이
         * 9시간 어긋난다. 호출자가 KST를 명시적으로 넘긴다.
         *
         * <p>경계는 포함이다(정확히 지금 끝나는 이벤트는 아직 진행중). 읽을 수 없는 {@code endDate}(null, 빈 값,
         * 파싱 불가. 예: 상시 이벤트)는 이벤트를 유지한다. 필터는 끝났다고 증명할 수 있는 이벤트만 없애고, 해석하지
         * 못했을 뿐인 이벤트는 없애지 않는다.
         */
        public boolean isOngoingAt(LocalDateTime nowKst) {
            if (endDate == null || endDate.isBlank()) {
                return true;
            }
            try {
                return !LocalDateTime.parse(endDate).isBefore(nowKst);
            } catch (DateTimeParseException e) {
                return true;
            }
        }
    }

    /** 공식 공지 하나. {@code date}가 최신순 정렬 키이고, {@code type}은 해석하지 않고 그대로 보여 주는 배지 문자열이다(D-04). */
    public record NewsNotice(String title, String link, String date, String type) {
    }

    /**
     * {@code GET /api/news} 응답 전체. {@code updatedAt}은 마지막으로 갱신에 성공한 시각(ISO-8601)이며, 캐시가
     * 비었거나 채워진 적이 없으면 {@code null}이다(D-07 정직성 신호).
     */
    public record NewsResponse(List<NewsEvent> events, List<NewsNotice> notices, String updatedAt) {
    }
}
