import type { EventImpactItem, EventImpactStatus } from '@/lib/schemas'

// 이벤트 영향 화면의 순수 포맷 함수 모음. changeRate 표기, 방향 색, 가격 표기, 상태 배지 정보,
// 희소/stale 판정의 단일 출처다. 표와 카드가 모두 이것을 쓰므로 둘이 서로 달라질 수 없다.

// 백엔드의 `changeRate`는 화면에 보이는 퍼센트가 아니라 비율이다(post/pre - 1, 소수 4자리. 예:
// 0.1230. EventImpactService.java에서 실측). 그래서 ×100을 하는 곳은 여기 한 곳뿐이다. 이를 잊으면
// +12.3%가 조용히 +0.1%로 왜곡된다. 출력: 부호 + 퍼센트 + 소수 1자리(0.123 → +12.3%, -0.04 → -4.0%,
// 0 → 0.0%). -0.0%는 나올 수 없다(=== 0 분기가 toFixed 전에 -0을 잡는다).
export function formatChangeRate(rate: number): string {
  const pct = Math.round(rate * 1000) / 10
  if (pct === 0) return '0.0%'
  if (pct > 0) return `+${pct.toFixed(1)}%`
  return `${pct.toFixed(1)}%` // 음수면 toFixed가 앞의 '-'를 그대로 둔다
}

// changeRate 방향 색: 한국 시장 관례를 따른다(D-05). 상승 = 빨강, 하락 = 파랑.
// index.css의 --up(green-600) / --down(red-600) 토큰은 일부러 쓰지 않는다. 그 토큰은 다른 의미
// 축(일반적인 가격 상승/하락)을 나타내며 이 화면과 정반대다. 이 화면을 보는 사람(로아 유저 · 국내
// 면접관)은 국내 거래소/MTS 관례(상승=빨강 · 하락=파랑)로 읽는다.
// 하락은 blue-700(#1D4ED8)으로, 강조색 blue-600(#2563EB)과 일부러 다르게 했다. 강조색은
// 구조(버튼/포커스/선택) 전용이고, 이 파랑은 글 속 숫자에만 쓴다.
// 값은 --change-* 토큰으로 올라갔다(다크모드, 2026-07-20). hex를 여기 박아두면 테마별 값을 가질 수
// 없다. 토큰 이름을 --up/--down과 따로 둔 이유는 index.css의 --change-* 주석에 그대로 옮겨 적었다.
export function changeRateColorClass(rate: number): string {
  if (rate > 0) return 'text-change-up' // 상승 = 빨강
  if (rate < 0) return 'text-change-down' // 하락 = 파랑
  return 'text-change-flat' // 보합 = 중립
}

// 천 단위로 끊은 가격(D-06). LatestPriceCard의 관례를 다시 쓴다.
export function formatPrice(n: number): string {
  return `${n.toLocaleString('ko-KR')} G`
}

// status → 라벨 + 의미색(D-07). ok = 초록(비교 가능), insufficient_data = 노랑(데이터 부족).
// Phase-7의 insufficient_data → warning 의미색을 그대로 확장한 것이다.
// 배지 컴포넌트가 항상 글자 라벨과 함께 보여준다(색만으로 의미를 전하지 않는다).
export const STATUS_BADGE_META: Record<EventImpactStatus, { label: string; className: string }> = {
  ok: { label: '비교 가능', className: 'bg-up/10 text-up' },
  insufficient_data: { label: '데이터 부족', className: 'bg-warning/10 text-warning' },
}

/*
  ok 행을 어떤 측정값으로 쟀는지(Phase 25). 따로 알릴 것이 없으면 null.
  SNAPSHOT_MIN은 이 화면 모든 숫자의 기본 의미(10분 최저 호가)라 라벨을 붙이면 군더더기다.
  DAILY_AVG는 다른 측정값(하루 전체의 체결 평균)이고 하루 단위로만 알 수 있어, 스냅샷 행 옆에 라벨
  없이 두면 둘이 같은 것처럼 보인다.
*/
export function anchorSourceLabel(item: EventImpactItem): string | null {
  return item.anchorSource === 'DAILY_AVG' ? '일별 평균 기준' : null
}

// 희소(sparse)와 stale을 기준점이 null인지만으로 구분한다(D-08). 이 코드는 30분 노후 기준값을
// 일부러 참조하지 않는다. 프론트가 백엔드 상수에 묶이지 않게 하려는 것이다(가장 정직한 태도다).
// EventImpactService.toImpactItem과 일치한다: 기간 안에 스냅샷이 0개인 쪽은 기준점이 null이고(=
// 희소), 두 기준점이 모두 있는데도 데이터 부족이면 백엔드가 이벤트에서 너무 멀다고 판단한 것이다(=
// stale).
export function insufficientReason(
  item: EventImpactItem,
): { kind: 'sparse' | 'stale'; inlineLabel: string; body: string } | null {
  if (item.status !== 'insufficient_data') return null
  if (item.preAnchorAt == null || item.postAnchorAt == null) {
    return {
      kind: 'sparse',
      inlineLabel: '데이터 부족 · 희소',
      body: '이벤트 전후 윈도우에 수집된 시세가 없어 비교 기준을 잡지 못했어요.',
    }
  }
  return {
    kind: 'stale',
    inlineLabel: '데이터 부족 · 오래됨',
    body: '기준 시각이 이벤트에서 너무 떨어져 비교를 신뢰할 수 없어요.',
  }
}
