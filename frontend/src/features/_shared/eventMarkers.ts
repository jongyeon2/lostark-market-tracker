import type { EventType } from '@/lib/schemas'

// 이벤트 종류의 색과 이름. 타임라인 그래프, 이벤트 배지, 홈의 이벤트 거르기가 함께 쓰므로 여기 한 곳에서 정한다.

// zod에서 나온 EventType enum을 키로 써서, 값을 빼거나 이름을 바꾸면 컴파일 오류가 난다. 색 표와
// 스키마가 항상 함께 움직인다.
// 색은 dataviz 검증기(scripts/validate_palette.js) 통과 팔레트 — 기존 4색과 합친 7색이 light 모드
// CVD/대비 전 항목 PASS(worst adjacent ΔE 15.1). 색만으로 구분하지 않고 항상 이름을 함께 적는다.
//
// 색은 --event-* 토큰이라 밝은 화면과 어두운 화면이 각자의 값을 쓴다.
export const EVENT_MARKERS: Record<EventType, { color: string; koLabel: string }> = {
  LOA_ON: { color: 'var(--event-loa-on)', koLabel: '로아ON' },
  MAJOR_UPDATE: { color: 'var(--event-major-update)', koLabel: '대규모 업데이트' },
  SEASON_END: { color: 'var(--event-season-end)', koLabel: '시즌 종료' },
  BALANCE_PATCH: { color: 'var(--event-balance-patch)', koLabel: '밸런스 패치' },
  // v1.5(EVT-01)에서 추가
  NEW_CLASS: { color: 'var(--event-new-class)', koLabel: '신규 캐릭터 출시' },
  NEW_RAID: { color: 'var(--event-new-raid)', koLabel: '신규 레이드 출시' },
  GENERAL_PATCH: { color: 'var(--event-general-patch)', koLabel: '일반 패치' },
}

// 이벤트가 있던 날을 나타내는 세로 점선의 모양.
export const MARKER_DASH = '4 4'
