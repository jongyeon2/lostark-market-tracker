package com.lostark.tracker.price.domain;

/**
 * {@code item_daily_stats}에 백필된 일별 평균 행의 출처(Phase 17.4, D-01). {@code @Enumerated(STRING)}으로 저장해
 * 표시 계층이 데이터의 출처를 정직하게 알릴 수 있고, 컬럼에 모르는 문자열이 있으면 매핑 경계에서 분명하게 실패한다.
 */
public enum DailyStatSource {

    /**
     * 소스 ①: 수집기가 이미 읽는 거래소 목록 응답에 들어 있는 {@code YDayAvgPrice}(전일 평균). 추가 비용이 없다.
     * 수집 틱마다 모든 워치리스트 품목에서 저장해 앞으로의 일별 평균 시계열을 쌓는다(BACKFILL-01).
     */
    YDAY_AVG,

    /**
     * 소스 ②: 상세 API의 {@code Stats[]}(최근 약 14일의 일별 평균). 기동 시와 하루 한 번 조회해 과거 공백을 채운다.
     * 재료와 각인서를 모두 채운다(BACKFILL-02). 각인서 상세에는 거래가 0인 원소도 함께 오므로
     * {@code LostarkApiClient.getItemDetail}이 실제 거래가 있는 원소를 고른다(quick 260707-tzj).
     */
    DETAIL_STATS
}
