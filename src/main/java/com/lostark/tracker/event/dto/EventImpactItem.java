package com.lostark.tracker.event.dto;

import com.lostark.tracker.event.domain.EventType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 게임 이벤트 하나가 조회 품목의 {@code min_price}에 미친 영향(IMPACT-01, D-01/D-07). v1 지표는 §79의 기준점 단일
 * 스냅샷 변동률이다. {@code changeRate = postPrice / prePrice - 1}이며, {@code prePrice}는
 * {@code [occurredAt - Nh, occurredAt]}의 마지막 스냅샷, {@code postPrice}는
 * {@code [occurredAt, occurredAt + Nh]}의 첫 스냅샷의 {@code min_price}다. 기간 평균이 아니라 기준점 스냅샷의
 * 가격이다.
 *
 * <p>{@code status}는 {@code "ok"}(기준점이 둘 다 있고, 05-02부터는 둘 다 신선함) 또는
 * {@code "insufficient_data"}다. 데이터가 부족한 이벤트는 영향
 * 필드({@code prePrice}/{@code postPrice}/{@code changeRate})가 {@code null}이다.
 * {@code preAnchorAt}/{@code postAnchorAt}은 이때도 각 쪽에서 찾은 기간 내 기준점 시각을 담고, 그쪽에 기간 내
 * 스냅샷이 없을 때만 {@code null}이다(호출자가 "데이터 없음"과 "오래된 데이터"를 구분할 수 있다, 05-02 D-05).
 *
 * <p>{@code changeRate}는 시간적 상관이며, 이벤트가 변동을 일으켰다는 주장이 아니다(PROJECT 전제 5).
 */
public record EventImpactItem(
        Long id,
        EventType eventType,
        String title,
        OffsetDateTime occurredAt,
        String status,
        OffsetDateTime preAnchorAt,
        OffsetDateTime postAnchorAt,
        Long prePrice,
        Long postPrice,
        BigDecimal changeRate,
        /**
         * {@code changeRate}를 계산한 측정값의 종류. 변동률이 없으면 {@code null}(Phase 25). {@code SNAPSHOT_MIN} =
         * 10분 최저 호가 기준점(기본값, Phase 5부터 그대로). {@code DAILY_AVG} = 백필된 일별 체결 평균가로, 스냅샷
         * 기준점이 없을 때만 쓴다. 한 변동률 안에서 둘을 섞지 않는다. 이 필드로 클라이언트는 행마다 어떤 기준으로
         * 측정했는지 알고, 모두 같은 것처럼 보이게 두지 않고 분명히 표시할 수 있다.
         */
        AnchorSource anchorSource
) {
}
