import type { CollectionHealth } from '@/lib/schemas'

/*
  17-01 / D-03: "수집 중"인지 "데이터 없음"인지 판단하는 유일한 곳. 대시보드의 ItemCard와
  TimelinePage가 쓴다. 화면은 CollectionHealth.status 원래 값을 직접 해석하지 않고,
  deriveCollectionEmptyKind()를 호출해 반환된 종류로 분기한다. 판단은 GET
  /api/health/collection(CollectionHealth)에서 바로 읽는다. HealthCard/StatusBadge가 이미 쓰는
  계약이라 백엔드 변경이 없다(D-08).

  - 'collecting': 실행 기록이 있고 파이프라인이 살아 있다(SUCCESS / PARTIAL_SUCCESS / 끝나지 않은
    상태). 데이터가 아직 쌓이는 중일 뿐이다. "수집기가 일하고 있다"는 정직한 상태다.
  - 'no-data': NO_RUNS(실행된 적 없음)나 FAILED, 또는 마지막 시도에서 쓸 만한 것을 얻지 못했다는
    진단 summaryMessage(AUTH_ERROR / RATE_LIMITED)가 있는 경우다.

  health가 아직 undefined면(React Query pending) 쓰는 쪽이 이미 로딩/스켈레톤을 그리고 있으므로
  기본값을 'collecting'으로 둔다. 거짓 "데이터 없음"보다 차분한 "살아 있음"을 택한 것이다.
*/
export type CollectionEmptyKind = 'collecting' | 'no-data'

export function deriveCollectionEmptyKind(health: CollectionHealth | undefined): CollectionEmptyKind {
  if (!health) return 'collecting'
  if (health.status === 'NO_RUNS' || health.status === 'FAILED') return 'no-data'
  if (health.summaryMessage === 'AUTH_ERROR' || health.summaryMessage === 'RATE_LIMITED') return 'no-data'
  return 'collecting'
}

/** 살아 있는지('수집 중')만 필요한 화면을 위한 편의 함수. */
export function isCollecting(health: CollectionHealth | undefined): boolean {
  return deriveCollectionEmptyKind(health) === 'collecting'
}
