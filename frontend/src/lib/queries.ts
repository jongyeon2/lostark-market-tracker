import { useMutation, useQuery } from '@tanstack/react-query'

import { ApiError } from '@/lib/api'
import {
  getCollectionRuns,
  getMissingPrices,
  getDailyVisits,
  getAutoRegistration,
  getItems,
  getPriceSummaries,
  getTimeline,
  getEventImpact,
  getNews,
  getAdminEvents,
  createAdminEvent,
  replaceAdminEvent,
  deleteAdminEvent,
  getCoupons,
  getMarketClasses,
  getAdventure,
  getAvatar,
  type MarketSort,
  type MarketDir,
  type EventImpactSort,
  getAdminCoupons,
  createAdminCoupon,
  replaceAdminCoupon,
  deleteAdminCoupon,
} from '@/lib/api'
import { queryClient } from '@/lib/queryClient'
import type {
  AdminCouponRequest,
  AdminEventRequest,
  EventType,
} from '@/lib/schemas'

/*
  엔드포인트마다 타입이 있는 React Query 훅 하나(D-01). 각 훅은 api.ts 함수(경계에서 zod로 응답을
  검증한다)를 고정된 queryKey로 감싼다. 마운트할 때 조회하는 D-02 정책은 QueryClient 기본값이
  정한다.
*/

export function useItems() {
  return useQuery({ queryKey: ['items'], queryFn: getItems })
}

/** 모든 품목의 시세 요약. 품목마다 최신가를 따로 부르지 않고 한 번에 받는다. */
export function usePriceSummaries() {
  return useQuery({ queryKey: ['price-summaries'], queryFn: getPriceSummaries })
}

export function useTimeline(id: number, from: string, to: string) {
  return useQuery({
    queryKey: ['timeline', id, from, to],
    queryFn: () => getTimeline(id, from, to),
  })
}

/*
  이벤트 영향. 필터·정렬·개수는 **서버가** 적용하므로 전부 쿼리 키에 들어간다(2026-07-20) —
  키가 같으면 캐시가 응답하고, 바뀌면 새로 받는다.

  placeholderData로 이전 결과를 유지한다: '더 보기'는 limit을 키워 다시 받는 방식이라 그때마다
  목록이 비었다가 다시 그려지면 방금까지 읽던 위치를 잃는다. 필터를 바꿀 때도 같은 이유.
*/
export function useEventImpact(
  id: number,
  window: number,
  params: { types: readonly EventType[]; sort: EventImpactSort; limit: number },
) {
  return useQuery({
    queryKey: ['event-impact', id, window, [...params.types].sort().join(','), params.sort, params.limit] as const,
    queryFn: () => getEventImpact(id, window, params),
    placeholderData: (prev) => prev,
  })
}

/*
  소식 패널(17.2): 대시보드에서 쓰는, 잘 바뀌지 않는 조회 하나. staleTime 5분이라 패널이 지나치게
  자주 다시 조회하지 않는다(백엔드도 6시간마다 갱신하는 Redis 캐시로 응답한다). 폴링은 없다.
  getNews가 GET /api/news를 zod 경계에서 검증하고, 프론트는 로스트아크를 직접 호출하지
  않는다(D-06).
*/
export function useNews() {
  return useQuery({ queryKey: ['news'], queryFn: getNews, staleTime: 5 * 60 * 1000 })
}

/*
  관리자 게임 이벤트 쿼리 + 이 프로젝트의 첫 TanStack mutation(D-10). 각 mutation의 onSuccess가
  ['admin-events'] 키를 무효화해 다시 조회하므로 서버 상태가 단일 출처로 남는다(낙관적 업데이트
  없음).
*/
const ADMIN_EVENTS_KEY = ['admin-events'] as const

/*
  관리자 화면이 읽는 것들. 켜 두고 보는 화면이라 다른 화면과 달리 1분마다 새로 받는다. 들어올 때도 저장해 둔 값을 쓰지 않고
  새로 받는다.
*/
const LIVE = { staleTime: 0, refetchInterval: 60 * 1000 } as const

export function useAdminEvents() {
  return useQuery({ queryKey: ADMIN_EVENTS_KEY, queryFn: getAdminEvents, ...LIVE })
}

function invalidateAdminEvents() {
  return queryClient.invalidateQueries({ queryKey: ADMIN_EVENTS_KEY })
}

export function useCreateEvent() {
  return useMutation({
    mutationFn: (body: AdminEventRequest) => createAdminEvent(body),
    onSuccess: invalidateAdminEvents,
  })
}

export function useReplaceEvent() {
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: AdminEventRequest }) => replaceAdminEvent(id, body),
    onSuccess: invalidateAdminEvents,
  })
}

export function useDeleteEvent() {
  return useMutation({
    mutationFn: (id: number) => deleteAdminEvent(id),
    onSuccess: invalidateAdminEvents,
  })
}

export function useCollectionRuns() {
  return useQuery({ queryKey: ['admin-collection-runs'], queryFn: getCollectionRuns, ...LIVE })
}

export function useMissingPrices() {
  return useQuery({ queryKey: ['admin-missing-prices'], queryFn: getMissingPrices, ...LIVE })
}

export function useDailyVisits() {
  return useQuery({ queryKey: ['admin-visits'], queryFn: getDailyVisits, ...LIVE })
}

export function useAutoRegistration() {
  return useQuery({ queryKey: ['admin-auto-registration'], queryFn: getAutoRegistration, ...LIVE })
}

/*
  쿠폰 쿼리 훅(Phase 17.3, COUPON-01). useCoupons는 대시보드가 쓰는 공개 조회다(키 ['coupons'],
  staleTime 5분. 잘 바뀌지 않는 관리자 데이터라 폴링 없음). 관리자 쿼리 + mutation은 게임 이벤트와
  같은 방식이지만, 각 mutation이 ['admin-coupons']와 ['coupons']를 모두 무효화해 관리자가 바꾼
  내용이 대시보드의 공개 패널에도 반영된다. COUPONS_KEY는 관리자 화면과 홈이 함께 쓰므로
  여기에 정의한다.
*/
const COUPONS_KEY = ['coupons'] as const

export function useCoupons() {
  return useQuery({ queryKey: COUPONS_KEY, queryFn: getCoupons, staleTime: 5 * 60 * 1000 })
}

// ---- 거래소 검색 (아바타·모험의 서 실시간 조회) ----
// 백엔드가 5분 캐시하므로 프론트 staleTime도 5분: 같은 검색·페이지는 재요청하지 않아 레이트리밋 예산을
// 아낀다(디바운스가 타이핑 폭주를, 캐시가 반복 요청을 막는 이중 방어). 직업 목록은 거의 안 변해 길게 둔다.

/*
  🔑 429 자동 재시도. 거래소 검색은 백그라운드 수집기와 레이트리밋 버킷(분당 90)을 공유하므로, 새 검색·
  페이지를 연달아 넘기면 일시적으로 429가 난다(실측: 새 검색 10회 중 6회). 전역 기본값 retry:1은 "즉시
  1회"라 버킷이 회복되기 전에 또 429를 맞고 에러 화면을 띄운다 — 사용자가 손으로 '다시 불러오기'를 눌러야
  했던 원인이다. 여기서는 시간 간격을 두고 몇 번 자동 재시도해 버킷이 회복되면 조용히 성공시킨다.

  429(레이트리밋)·502(업스트림 일시 장애)만 재시도한다. 400(잘못된 정렬·직업)·404는 재시도해도 안
  고쳐지므로 즉시 에러로 둔다(무의미한 반복 호출로 예산을 더 태우지 않는다).
  버킷은 분당 90 = 초당 1.5로 회복되므로 1초만 기다려도 대개 토큰이 돌아온다(백오프 1s→2s→4s, 상한 6s).
  다음 수집 직전이거나 로스트아크가 429를 돌려준 뒤에는 더 오래 막힐 수 있고, 그때는 에러 화면이 뜬다.
*/
function marketRetry(failureCount: number, error: unknown): boolean {
  if (error instanceof ApiError) {
    if (error.status === 429 || error.status === 502) return failureCount < 4
    return false // 400·404 등은 재시도 무의미
  }
  return failureCount < 2 // 네트워크 오류 등은 몇 번 더
}
const marketRetryDelay = (attempt: number) => Math.min(1000 * 2 ** attempt, 6000)

export type MarketSearchParams = {
  q: string
  sort: MarketSort
  dir: MarketDir
  page: number
}

const MARKET_CLASSES_KEY = ['market-classes'] as const

export function useMarketClasses() {
  return useQuery({
    queryKey: MARKET_CLASSES_KEY,
    queryFn: getMarketClasses,
    staleTime: 60 * 60 * 1000, // 1h — 직업 목록은 신규 직업이 나올 때만 바뀐다
    retry: marketRetry,
    retryDelay: marketRetryDelay,
  })
}

/*
  모험의 서 전량. 인자가 없다 — 대륙 전환·검색·정렬이 전부 로컬이라 쿼리 키가 하나뿐이고, 그래서
  대륙을 아무리 눌러도 네트워크 요청이 0이다(placeholderData로 깜빡임을 막을 이유도 사라졌다).
  staleTime은 서버 캐시 TTL(10분)에 맞춘다 — 더 짧게 잡아도 서버가 같은 캐시를 돌려줄 뿐이다.
*/
export function useAdventure() {
  return useQuery({
    queryKey: ['market-adventure'] as const,
    queryFn: getAdventure,
    staleTime: 10 * 60 * 1000,
    retry: marketRetry, // 429 자동 재시도(위 marketRetry 참조) — 수동 '다시 불러오기' 불필요
    retryDelay: marketRetryDelay,
  })
}

export function useAvatar(params: MarketSearchParams & { characterClass: string; part: string }) {
  return useQuery({
    queryKey: ['market-avatar', params.characterClass, params.part, params.q, params.sort, params.dir, params.page] as const,
    queryFn: () =>
      getAvatar({
        characterClass: params.characterClass,
        part: params.part,
        q: params.q || undefined,
        sort: params.sort,
        dir: params.dir,
        page: params.page,
      }),
    staleTime: 5 * 60 * 1000,
    // 쪽, 정렬, 검색어만 바뀌면 새 목록이 올 때까지 앞의 목록을 남긴다. 직업이나 부위가 바뀌면 다른 아바타라 남기지 않는다.
    placeholderData: (prev, prevQuery) =>
      prevQuery?.queryKey[1] === params.characterClass && prevQuery.queryKey[2] === params.part ? prev : undefined,
    retry: marketRetry,
    retryDelay: marketRetryDelay,
  })
}

const ADMIN_COUPONS_KEY = ['admin-coupons'] as const

export function useAdminCoupons() {
  return useQuery({ queryKey: ADMIN_COUPONS_KEY, queryFn: getAdminCoupons, ...LIVE })
}

function invalidateCoupons() {
  // 관리자가 바꾸면 관리자 목록과 공개 대시보드 패널을 모두 새로 고쳐야 한다.
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: ADMIN_COUPONS_KEY }),
    queryClient.invalidateQueries({ queryKey: COUPONS_KEY }),
  ])
}

export function useCreateCoupon() {
  return useMutation({
    mutationFn: (body: AdminCouponRequest) => createAdminCoupon(body),
    onSuccess: invalidateCoupons,
  })
}

export function useReplaceCoupon() {
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: AdminCouponRequest }) =>
      replaceAdminCoupon(id, body),
    onSuccess: invalidateCoupons,
  })
}

export function useDeleteCoupon() {
  return useMutation({
    mutationFn: (id: number) => deleteAdminCoupon(id),
    onSuccess: invalidateCoupons,
  })
}
