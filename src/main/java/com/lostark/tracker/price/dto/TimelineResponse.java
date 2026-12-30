package com.lostark.tracker.price.dto;

import com.lostark.tracker.event.dto.EventPoint;
import java.util.List;

/**
 * 타임라인 조회 응답. 독립된 두 배열(D-04): {@code snapshots}는 기간의 가격 선(원본 점, 범위가 다운샘플링되면
 * {@code avg(min_price)} 버킷)이고, {@code events}는 겹치는 게임 이벤트로 절대 다운샘플링하지 않는다.
 *
 * <p>{@code downsampled}는 서버가 스냅샷을 집계했는지(원본 점 수 &gt; N) 알려 주고,
 * {@code bucketWidth}({@code "hour"}/{@code "day"}, 원본이면 null)는 선택된 {@code date_trunc} 단위다(D-08).
 * {@code day}는 한국 날짜이고, 버킷의 시각은 한국 자정이라 UTC로는 전날 15:00으로 나간다.
 * 스냅샷은 {@link PricePoint}이므로 원본 점과 버킷 점의 형태가 같다.
 *
 * <p>{@code iconUrl}/{@code itemGroup}/{@code roleGroup}은 최상위 메타데이터로 담은 품목의 정적 부가 정보다(조회
 * 경로에 추가된 값이며 범위 조회는 캐시하지 않는다). 컨트롤러가 findById로 채운다.
 *
 * <p>{@code backfill}(Phase 17.4, BACKFILL-03)은 세 번째 독립 배열로, 기간 안의 백필된 일별 체결
 * 평균({@link DailyStatPoint})이다. 일별 체결 평균과 실시간 최저 호가는 다른 지표이므로 {@code snapshots}와
 * 분리하며 한 선으로 이으면 안 된다(D-02). 기간에 백필이 없으면 빈 배열이다(null은 아니다).
 */
public record TimelineResponse(
        boolean downsampled,
        String bucketWidth,
        List<PricePoint> snapshots,
        List<EventPoint> events,
        String iconUrl,
        String itemGroup,
        String roleGroup,
        List<DailyStatPoint> backfill
) {
}
