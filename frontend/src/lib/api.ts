import {
  collectionHealthSchema,
  trackedItemSchema,
  trackedItemsSchema,
  latestPriceSchema,
  timelineSchema,
  eventImpactSchema,
  gameEventResponseSchema,
  gameEventsSchema,
  newsResponseSchema,
  couponSchema,
  couponsSchema,
  marketSearchResponseSchema,
  marketClassesSchema,
  type MarketSearchResponse,
  type MarketClasses,
  type CollectionHealth,
  type TrackedItem,
  type TrackedItems,
  type LatestPrice,
  type Timeline,
  type EventImpact,
  type EventType,
  type AdminEventRequest,
  type AdminItemRequest,
  type GameEventResponse,
  type GameEvents,
  type NewsResponse,
  type Coupon,
  type Coupons,
  type AdminCouponRequest,
} from '@/lib/schemas'
import { getAdminSecret } from '@/features/admin/auth/adminSecret'

/*
  타입이 있는 단일 API 클라이언트(D-12). 모든 응답을 경계에서 짝이 되는 zod 스키마의 .parse로
  검증한다(D-06). 2xx가 아니거나 스키마가 맞지 않으면 예외를 던진다. 그래서 400(잘못된 기간 /
  window) · 404(모르는 품목) · 계약 어긋남이 React Query 오류로 드러나 공용 ErrorState로
  이어지고("분명하게 실패"), 조용히 빈 화면이 되지 않는다. 경로는 상대 경로 /api/...다(개발에서는
  07-01의 Vite 프록시가 :8080으로 넘겨 같은 출처로 보인다). 공개 조회 엔드포인트는 permitAll이라
  인증 헤더가 없다. 재시도 정책은 여기가 아니라 React Query에 있다.
*/

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly url: string,
  ) {
    super(`API ${status} for ${url}`)
    this.name = 'ApiError'
  }
}

async function request(path: string): Promise<unknown> {
  const res = await fetch(path, { headers: { Accept: 'application/json' } })
  if (!res.ok) {
    // HTTP 상태를 드러내, 400/404가 조용히 빈 화면이 되지 않고 화면의 ErrorState에 닿게 한다.
    throw new ApiError(res.status, path)
  }
  return res.json()
}

export async function getCollectionHealth(): Promise<CollectionHealth> {
  return collectionHealthSchema.parse(await request('/api/health/collection'))
}

export async function getItems(): Promise<TrackedItems> {
  return trackedItemsSchema.parse(await request('/api/items'))
}

export async function getLatestPrice(id: number): Promise<LatestPrice> {
  return latestPriceSchema.parse(await request(`/api/items/${id}/latest`))
}

export async function getTimeline(id: number, from: string, to: string): Promise<Timeline> {
  const qs = new URLSearchParams({ from, to }).toString()
  return timelineSchema.parse(await request(`/api/items/${id}/prices?${qs}`))
}

/** occurred_at 정렬 방향 — 백엔드 화이트리스트 vocabulary 그대로. 다른 값은 400이다. */
export type EventImpactSort = 'occurred_desc' | 'occurred_asc'

/*
  이벤트 영향 조회. types/sort/limit은 **서버가** 적용한다(2026-07-20) — 이벤트가 만 건 쌓이면
  응답이 3~4MB라, 다 받아놓고 클라이언트에서 거르면 문제의 절반만 해결된다.
  types를 비우면 전체(서버 기본값)이므로 굳이 7종을 나열해 보내지 않는다.
*/
export async function getEventImpact(
  id: number,
  window: number,
  params: { types?: readonly EventType[]; sort: EventImpactSort; limit: number },
): Promise<EventImpact> {
  const qs = new URLSearchParams({
    window: String(window),
    sort: params.sort,
    limit: String(params.limit),
  })
  if (params.types && params.types.length > 0) {
    qs.set('types', params.types.join(','))
  }
  return eventImpactSchema.parse(await request(`/api/items/${id}/event-impact?${qs.toString()}`))
}

// GET /api/news (17.2): 공개 조회. 프론트는 로스트아크를 직접 호출하지 않는다(D-06). 다른 조회와
// 같은 zod 경계라, 2xx가 아니거나 스키마가 맞지 않으면 예외를 던져 패널의 ErrorState로 간다.
export async function getNews(): Promise<NewsResponse> {
  return newsResponseSchema.parse(await request('/api/news'))
}

/*
  관리자 쓰기 기능(Phase 15). 위의 공개 조회용 `request`와 달리 관리자 호출에는 모두 X-Admin-Secret
  헤더가 붙는다. sessionStorage(adminSecret.ts, D-01)에서 읽어 여기서 붙이므로 호출하는 쪽은 헤더를
  다루지 않는다. 로그인한 뒤 어디서든 401이 나면 비밀값이 낡았거나 바뀌었다는 뜻이다. 오류가
  전파되기 전에, 등록된 onAdminUnauthorized 핸들러가 전역 자동 로그아웃을 실행한다(D-03). 비밀값은
  로그로 남기거나 예외 메시지에 넣지 않는다. ApiError에는 상태 코드 + 경로만 담긴다.
*/
let onAdminUnauthorized: () => void = () => {}

/**
 * AdminAuthProvider가 한 번 등록한다. adminRequest에서 401이 나면 전역 자동 로그아웃을
 * 실행한다(D-03).
 */
export function setAdminUnauthorizedHandler(handler: () => void): void {
  onAdminUnauthorized = handler
}

type AdminMethod = 'GET' | 'POST' | 'PUT' | 'DELETE'

export async function adminRequest(
  path: string,
  { method, body }: { method: AdminMethod; body?: unknown },
): Promise<unknown> {
  const headers: Record<string, string> = {
    Accept: 'application/json',
    'X-Admin-Secret': getAdminSecret() ?? '',
  }
  const init: RequestInit = { method, headers }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    init.body = JSON.stringify(body)
  }
  const res = await fetch(path, init)
  if (!res.ok) {
    // 낡았거나 바뀐 비밀값: 오류가 호출한 쪽에 닿기 전에 자동 로그아웃한다(D-03).
    if (res.status === 401) {
      onAdminUnauthorized()
    }
    throw new ApiError(res.status, path)
  }
  // 204 No Content(DELETE)에는 JSON 본문이 없다.
  return res.status === 204 ? undefined : res.json()
}

/*
  부수 효과가 없는 로그인 확인(D-02). 아무것도 바꾸지 않는 GET이며, sessionStorage가 아니라
  넘겨받은 비밀값을 쓴다(저장은 성공했을 때만 호출한 쪽이 한다). 200 ⇒ 유효, 401 ⇒ 거절, 그 밖의
  2xx 아닌 응답이나 네트워크 예외 ⇒ 연결 실패이며 로그인 폼이 거절과 구분해 보여준다.
*/
export async function probeAdminSecret(secret: string): Promise<boolean> {
  const res = await fetch('/api/admin/events', {
    headers: { Accept: 'application/json', 'X-Admin-Secret': secret },
  })
  if (res.status === 200) {
    return true
  }
  if (res.status === 401) {
    return false
  }
  throw new ApiError(res.status, '/api/admin/events')
}

// ---- 관리자 게임 이벤트 CRUD (Phase 15, ADMINUI-03) ----
// 각 함수는 adminRequest를 감싸고 응답을 zod 경계 스키마로 검증한다(쓰기 경로의 D-05/06).
// occurredAt은 UTC ISO '...Z' 문자열로 오간다(변환은 폼에서 한다, D-08).

export async function getAdminEvents(): Promise<GameEvents> {
  return gameEventsSchema.parse(await adminRequest('/api/admin/events', { method: 'GET' }))
}

export async function createAdminEvent(body: AdminEventRequest): Promise<GameEventResponse> {
  return gameEventResponseSchema.parse(
    await adminRequest('/api/admin/events', { method: 'POST', body }),
  )
}

export async function replaceAdminEvent(
  id: number,
  body: AdminEventRequest,
): Promise<GameEventResponse> {
  return gameEventResponseSchema.parse(
    await adminRequest(`/api/admin/events/${id}`, { method: 'PUT', body }),
  )
}

export async function deleteAdminEvent(id: number): Promise<void> {
  // 204 No Content: adminRequest가 undefined로 끝난다. 파싱할 것이 없다.
  await adminRequest(`/api/admin/events/${id}`, { method: 'DELETE' })
}

// ---- 관리자 워치리스트 품목 CRUD (Phase 15, ADMINUI-04) ----
// 15-01의 읽기 전용 GET /api/admin/items(활성+비활성, D-13)를 쓴다. 응답은 기존 trackedItemSchema
// 경계를 그대로 쓴다(새 스키마 없음). 409(활성 품목 중복)는 ApiError로 드러나 폼이 따로 처리할 수
// 있다.

export async function getAdminItems(): Promise<TrackedItems> {
  return trackedItemsSchema.parse(await adminRequest('/api/admin/items', { method: 'GET' }))
}

export async function addAdminItem(body: AdminItemRequest): Promise<TrackedItem> {
  // POST는 생성(201)과 재활성(200)을 겸한다. 백엔드가 externalItemId와 tradeRemainCount로 기존 행을
  // 찾아 나눈다(D-13, V11).
  return trackedItemSchema.parse(await adminRequest('/api/admin/items', { method: 'POST', body }))
}

export async function deactivateAdminItem(id: number): Promise<void> {
  // 204 소프트 삭제(active=false. 행과 가격 이력은 보존된다, 백엔드 D-03).
  await adminRequest(`/api/admin/items/${id}`, { method: 'DELETE' })
}

// ---- 쿠폰 조회 + 관리자 CRUD (Phase 17.3, COUPON-01) ----
// 공개용 getCoupons는 GET /api/coupons(미만료, 먼저 만료되는 것부터)를 쓰며 대시보드가 읽는다.
// 관리자 함수는 게임 이벤트 CRUD와 같은 구성이다: adminRequest가 X-Admin-Secret을 붙이고 응답마다
// zod 경계에서 검증한다. expiresAt은 "YYYY-MM-DD" 날짜 문자열 그대로 오간다(KST 변환 없음, D-01).
// 프론트는 로스트아크를 직접 호출하지 않는다.

export async function getCoupons(): Promise<Coupons> {
  return couponsSchema.parse(await request('/api/coupons'))
}

// ---- 거래소 검색 read (아바타·모험의 서 실시간 조회) ----
// GET /api/market/{adventure,avatar,classes} — 백엔드가 거래소를 조회·캐시해 서빙한다.
// 프론트는 로스트아크를 직접 호출하지 않는다(D-06): 실 키는 서버 env에만 있고 호출 예산은 백엔드가 관리.
// 정렬·직업·부위는 백엔드가 화이트리스트 검증하므로 잘못된 값은 400 → ApiError로 화면 ErrorState.

export type MarketSort = 'min_price' | 'recent_price'
export type MarketDir = 'asc' | 'desc'

export async function getMarketClasses(): Promise<MarketClasses> {
  return marketClassesSchema.parse(await request('/api/market/classes'))
}

/*
  모험의 서 전량(~140). 파라미터가 없다 — 대륙 분류·검색·정렬을 전부 클라이언트가 이 140행 위에서
  하기 때문이다(대륙 매핑은 features/market/tomes.ts). 서버는 10분 캐시라 대륙을 아무리 눌러도
  API 호출이 늘지 않는다.
*/
export async function getAdventure(): Promise<MarketSearchResponse> {
  return marketSearchResponseSchema.parse(await request('/api/market/adventure'))
}

export async function getAvatar(params: {
  characterClass: string
  part?: string
  q?: string
  sort: MarketSort
  dir: MarketDir
  page: number
}): Promise<MarketSearchResponse> {
  const qs = new URLSearchParams({
    class: params.characterClass,
    sort: params.sort,
    dir: params.dir,
    page: String(params.page),
  })
  if (params.part) qs.set('part', params.part)
  if (params.q) qs.set('q', params.q)
  return marketSearchResponseSchema.parse(await request(`/api/market/avatar?${qs.toString()}`))
}

export async function getAdminCoupons(): Promise<Coupons> {
  return couponsSchema.parse(await adminRequest('/api/admin/coupons', { method: 'GET' }))
}

export async function createAdminCoupon(body: AdminCouponRequest): Promise<Coupon> {
  return couponSchema.parse(await adminRequest('/api/admin/coupons', { method: 'POST', body }))
}

export async function replaceAdminCoupon(id: number, body: AdminCouponRequest): Promise<Coupon> {
  return couponSchema.parse(
    await adminRequest(`/api/admin/coupons/${id}`, { method: 'PUT', body }),
  )
}

export async function deleteAdminCoupon(id: number): Promise<void> {
  // 204 No Content: adminRequest가 undefined로 끝난다. 파싱할 것이 없다.
  await adminRequest(`/api/admin/coupons/${id}`, { method: 'DELETE' })
}
