package com.lostark.tracker.price.dto;

import com.lostark.tracker.price.domain.ItemDailyStat;

/**
 * 타임라인에 쓰는 백필된 일별 평균 한 점(Phase 17.4, BACKFILL-03). {@code statDate}는 달력 날짜(yyyy-MM-dd, KST),
 * {@code avgPrice}는 그날의 체결 평균, {@code source}는 출처({@code YDAY_AVG} / {@code DETAIL_STATS})다. 실시간
 * 최저 호가인 {@code snapshots}와 별도 배열에 담아 두 지표가 한 선에 섞이지 않게 한다(D-02). {@code tradeCount}는
 * 그날의 거래량이며 모르면 null이다(YDAY_AVG 행, V12 이전 행).
 */
public record DailyStatPoint(String statDate, double avgPrice, Long tradeCount, String source) {

    public static DailyStatPoint from(ItemDailyStat s) {
        return new DailyStatPoint(s.getStatDate().toString(), s.getAvgPrice().doubleValue(),
                s.getTradeCount(), s.getSource().name());
    }
}
