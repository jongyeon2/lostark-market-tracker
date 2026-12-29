package com.lostark.tracker.event.dto;

/**
 * {@code change_rate}를 계산한 측정값의 종류(Phase 25, IMPACT-V2-01).
 *
 * <p>이벤트 영향 지표를 볼 수 있는 기준은 두 가지이고 서로 바꿔 쓸 수 없다. {@link #SNAPSHOT_MIN}은
 * {@code price_snapshot.min_price}(10분 틱 시점의 최저 호가)를, {@link #DAILY_AVG}는
 * {@code item_daily_stats.avg_price}(하루 전체의 체결 평균가)를 읽는다. 둘을 하나씩 섞은 비율은 의미가 없으므로
 * 변동률은 항상 한 소스 안에서만 계산한다. 이 enum은 어느 쪽을 썼는지 알려 주어, 모든 행이 같은 의미라고 독자가
 * 짐작하게 두지 않고 화면이 표시할 수 있게 한다.
 */
public enum AnchorSource {

    /** 10분 틱의 최저 호가 앵커 — 이벤트 구간에 스냅샷이 있으면 항상 쓰는 기본 기준(Phase 5의 의미 그대로). */
    SNAPSHOT_MIN,

    /**
     * 백필 일별 체결 평균가 앵커 — 스냅샷이 전혀 없는 이벤트, 즉 수집 시작 이전 이벤트를 위한 대체 기준. 하루 한
     * 점이라 더 거칠지만 실제로 측정된 데이터다.
     */
    DAILY_AVG
}
