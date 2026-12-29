import type { EventType } from '@/lib/schemas'

// 이벤트 마커의 색/라벨(D-01, 09-UI-SPEC Event Marker Palette)과 다운샘플 버킷 폭 문구(D-08)의 단일
// 출처. 차트, 범례, 이벤트 배지가 모두 이것을 쓰므로 의미→색 대응이 여기 한 곳에서 정해진다.

// zod에서 나온 EventType enum을 키로 써서, 값을 빼거나 이름을 바꾸면 컴파일 오류가 난다. 색 표와
// 스키마가 항상 함께 움직인다.
// 색은 dataviz 검증기(scripts/validate_palette.js) 통과 팔레트 — 기존 4색과 합친 7색이 light 모드
// CVD/대비 전 항목 PASS(worst adjacent ΔE 15.1). 마커는 대시 수직선 + 범례 한글 라벨로 색-only
// 의존이 아니다(2차 인코딩).
//
// 다크모드(2026-07-20): hex를 --event-* 토큰으로 올렸다. light 값은 그대로고 다크 값만 추가됐다.
// 여기가 var()를 담아도 소비처는 하나도 안 바뀐다 — 차트는 SVG `stroke`, 배지는 inline
// `style.borderColor/color`, 범례는 inline `style.backgroundColor`인데 셋 다 CSS 변수를 그대로
// 받는다.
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

// ReferenceLine 마커의 세로 점선 모양(09-UI-SPEC). 실선인 가격 선과 모양이 달라 색만으로 의미를
// 전하지 않는다(접근성).
export const MARKER_DASH = '4 4'
export const MARKER_STROKE_WIDTH = 1.5

// 백엔드는 bucketWidth를 "hour" 또는 "day"로 반환한다(DownsampleService.java chooseBucketUnit()에서
// 확인). 09-UI-SPEC 문구 초안이 가정한 "1h"가 아니다. 이 도우미가 둘을 맞추는 유일한 곳이라
// 다운샘플 배지가 사실대로 읽힌다.
export function bucketWidthLabel(bucketWidth: string | null): string {
  if (bucketWidth === null) return ''
  if (bucketWidth === 'hour') return '1시간'
  if (bucketWidth === 'day') return '1일'
  return bucketWidth // 정직한 대체: 틀린 문구 대신 원래 값을 보여준다
}
