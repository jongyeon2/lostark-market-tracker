import { z } from 'zod'

/*
  zod가 조회 DTO의 단일 출처다(D-05). TypeScript 타입은 z.infer로 끌어내므로 타입과 검증이 절대
  어긋나지 않는다. 스키마는 REQUIREMENTS의 "실제 API 계약" 표와 1:1로 직접 작성했다(백엔드 변경
  없음, OpenAPI 코드 생성 없음).

  시각은 모두 UTC ISO-8601 문자열("...Z")이고 KST 표기는 formatKst()가 맡는다(소식·쿠폰의 날짜와
  백필 statDate는 예외이며 아래 해당 스키마에 적었다).
  백엔드에서 null이 될 수 있는 필드는 .nullable()로 나타낸다. 데이터가 부족해 생긴 null이 나중에
  차트를 조용히 망치는 대신 경계에서 분명하게 실패한다(D-06).
  .strict()는 쓰지 않는다. 모르는 키는 버리므로 나중에 백엔드 필드가 늘어도 호환된다.
*/

// EventType enum: 타임라인 이벤트와 이벤트 영향 항목이 함께 쓴다.
export const eventTypeSchema = z.enum([
  'LOA_ON',
  'MAJOR_UPDATE',
  'SEASON_END',
  'BALANCE_PATCH',
  // v1.5(EVT-01)에서 추가 — 백엔드 EventType과 1:1
  'NEW_CLASS',
  'NEW_RAID',
  'GENERAL_PATCH',
])
export type EventType = z.infer<typeof eventTypeSchema>

// RoleGroup enum: 품목의 역할 구분. 조회 DTO의 부가 정보 필드가 함께 쓴다.
// 백엔드 타입은 자유 String이지만 실제로는 DEALER/SUPPORT/MATERIAL 또는 null만 채운다(13-02).
// z.enum으로 두면 모르는 값이 잘못된 구분으로 배지/정렬에 조용히 흘러가지 않고 .parse 경계에서
// 분명하게 실패한다(D-06).
export const roleGroupSchema = z.enum(['DEALER', 'SUPPORT', 'MATERIAL'])
export type RoleGroup = z.infer<typeof roleGroupSchema>

// ---- 관리자 화면의 현황 ----

// GET /api/admin/collection/runs: 최근 24시간에 끝난 수집(오래된 순). noListing은 매물이 없던 품목 수로 실패가 아니다.
export const collectionRunSchema = z.object({
  startedAt: z.string(),
  status: z.string(),
  succeeded: z.number(),
  noListing: z.number(),
  failed: z.number(),
  reason: z.string().nullable(), // AUTH_ERROR | RATE_LIMITED | null
})
export type CollectionRun = z.infer<typeof collectionRunSchema>

// GET /api/admin/collection/missing-prices: collectedAt에 한 수집에서 시세를 받지 못한 품목. 오류가 먼저 온다.
export const missingPriceSchema = z.object({
  itemId: z.number(),
  name: z.string(),
  tradeRemainCount: z.number().nullable(),
  reason: z.string(), // NO_LISTING이면 매물이 없을 뿐이고 나머지는 오류다
  lastPricedAt: z.string().nullable(),
})
export type MissingPrice = z.infer<typeof missingPriceSchema>
export const missingPricesSchema = z.object({
  collectedAt: z.string().nullable(),
  items: z.array(missingPriceSchema),
})
export type MissingPrices = z.infer<typeof missingPricesSchema>

// GET /api/admin/visits: 최근 14일. date는 한국 날짜 "YYYY-MM-DD"이고, 아무도 오지 않은 날은 빠진다.
export const dailyVisitSchema = z.object({ date: z.string(), visitors: z.number() })
export type DailyVisit = z.infer<typeof dailyVisitSchema>

// GET /api/admin/events/auto-registration: 공지 목록을 마지막으로 읽은 시각. 기록이 없으면 null.
export const autoRegistrationSchema = z.object({ lastCheckedAt: z.string().nullable() })
export type AutoRegistration = z.infer<typeof autoRegistrationSchema>

// GET /api/items  ->  배열
export const trackedItemSchema = z.object({
  id: z.number(),
  externalItemId: z.string(),
  displayName: z.string(),
  category: z.string(),
  active: z.boolean(),
  // 정적 부가 정보(Phase 13, 최상위): CDN 아이콘 URL, 자유 형식 itemGroup("각인서"…), 역할 구분.
  // 시드가 채우지 않았으면 null이고, roleGroup은 모르는 값이면 분명하게 실패한다.
  iconUrl: z.string().nullable(),
  itemGroup: z.string().nullable(),
  roleGroup: roleGroupSchema.nullable(),
  // 거래 조건(V11): 2부 주문서처럼 같은 Id·이름이 거래 조건별 품목일 때만 값이 있다. 0 = 구매 후 거래 불가,
  // n = 구매 시 거래 n회 가능. 일반 품목은 null — 화면 라벨은 itemLabel()이 붙인다.
  tradeRemainCount: z.number().int().nullable(),
})
export type TrackedItem = z.infer<typeof trackedItemSchema>

export const trackedItemsSchema = z.array(trackedItemSchema)
export type TrackedItems = z.infer<typeof trackedItemsSchema>

// GET /api/items/summary -> 시세 표의 한 줄에 필요한 값. 가격이 한 번도 없던 품목은 목록에 없다.
// 모든 값의 기준은 지금이 아니라 collectedAt(그 품목의 마지막 가격을 모은 시각)이다.
export const priceSummarySchema = z.object({
  itemId: z.number(),
  minPrice: z.number(),
  collectedAt: z.string(),
  dayAgoPrice: z.number().nullable(),
  changeRate: z.number().nullable(), // 0.05 = 24시간 전보다 5% 오름
  // 24시간 간격, 오래된 순. 마지막 점은 minPrice라서 항상 하나 이상 있다.
  trend: z.array(z.object({ collectedAt: z.string(), minPrice: z.number() })).min(1),
})
export type PriceSummary = z.infer<typeof priceSummarySchema>

// GET /api/items/{id}/prices?from=&to=
export const pricePointSchema = z.object({
  collectedAt: z.string(),
  minPrice: z.number(),
  sampleCount: z.number().nullable(), // 원본(다운샘플하지 않은) 점이면 null
})
export type PricePoint = z.infer<typeof pricePointSchema>

export const eventPointSchema = z.object({
  occurredAt: z.string(),
  eventType: eventTypeSchema,
  title: z.string(),
})
export type EventPoint = z.infer<typeof eventPointSchema>

// 백필 일평균 점(Phase 17.4). 스냅샷과는 다른 측정값이다. statDate는 달력 날짜
// "YYYY-MM-DD"(KST)이고 avgPrice는 그날의 체결 평균이며(최저 호가가 아니다) source로 출처를
// 표시한다. source는 z.enum이라 모르는 출처면 .parse에서 분명하게 실패한다(roleGroup 선례).
export const dailyStatSourceSchema = z.enum(['YDAY_AVG', 'DETAIL_STATS'])
export type DailyStatSource = z.infer<typeof dailyStatSourceSchema>

export const dailyStatPointSchema = z.object({
  statDate: z.string(), // 날짜만 있는 "YYYY-MM-DD"(KST). formatKst가 아니라 KST 자정에 놓는다
  avgPrice: z.number(),
  source: dailyStatSourceSchema,
})
export type DailyStatPoint = z.infer<typeof dailyStatPointSchema>

export const timelineSchema = z.object({
  downsampled: z.boolean(),
  bucketWidth: z.string().nullable(), // 다운샘플했으면 "hour" 또는 "day", 원본이면 null
  snapshots: z.array(pricePointSchema),
  events: z.array(eventPointSchema),
  // 최상위 메타데이터로 붙는 품목 부가 정보(컨트롤러가 findById로 채운다. 기간 조회는 캐시하지
  // 않는다).
  iconUrl: z.string().nullable(),
  itemGroup: z.string().nullable(),
  roleGroup: roleGroupSchema.nullable(),
  // 백필한 일평균. 스냅샷과 별개의 시리즈다(D-02 섞지 않음). .default([]) 덕분에 backfill 필드가
  // 없는 예전 백엔드 응답도 파싱에 실패하지 않는다.
  backfill: z.array(dailyStatPointSchema).default([]),
})
export type Timeline = z.infer<typeof timelineSchema>

// GET /api/items/{id}/event-impact?window=N
export const eventImpactStatusSchema = z.enum(['ok', 'insufficient_data'])
export type EventImpactStatus = z.infer<typeof eventImpactStatusSchema>

export const eventImpactItemSchema = z.object({
  id: z.number(),
  eventType: eventTypeSchema,
  title: z.string(),
  occurredAt: z.string(),
  status: eventImpactStatusSchema,
  // status가 insufficient_data면 가격/changeRate가 null이다. 명시적으로 나타내 null이 뒤에서 진짜
  // 숫자인 척할 수 없게 한다.
  // 이때 기준점 시각은 기간 안에 스냅샷이 없는 쪽만 null이고, 있으면 그대로 온다(희소와 stale을
  // 이것으로 구분한다). DAILY_AVG 행에서는 둘 다 null이다. 일평균은 시점이 아니라 날짜에 속하기
  // 때문이다.
  preAnchorAt: z.string().nullable(),
  postAnchorAt: z.string().nullable(),
  prePrice: z.number().nullable(),
  postPrice: z.number().nullable(),
  changeRate: z.number().nullable(),
  // changeRate를 어떤 측정값으로 구했는지(Phase 25): SNAPSHOT_MIN = 10분 최저 호가(기본), DAILY_AVG
  // = 백필 일별 체결 평균(스냅샷이 없는 과거 이벤트). z.enum이라 모르는 출처는 라벨 없는 숫자로
  // 그려지지 않고 .parse에서 분명하게 실패한다(roleGroup 선례).
  anchorSource: z.enum(['SNAPSHOT_MIN', 'DAILY_AVG']).nullable(),
})
export type EventImpactItem = z.infer<typeof eventImpactItemSchema>

// 평평한 모양이다. 실제 백엔드 레코드 EnrichedEventImpactResponse({ itemId, window, totalCount,
// firstDataDate, iconUrl, itemGroup, roleGroup, events })에 맞췄다. 컨트롤러가 EventImpactResponse에 부가 정보를
// 최상위 필드로 붙인다. 중첩된 `enrichment` 객체가 아니다(CONTEXT/UI-SPEC의 중첩이라는 표현은
// 틀렸고, 백엔드 레코드가 기준이다).
export const eventImpactSchema = z.object({
  itemId: z.number(),
  window: z.number(),
  // 타입 필터를 통과한 전체 건수 — events.length가 아니다(서버가 limit으로 잘라 보낸다).
  // "전체 N건 중 M건"을 정직하게 쓰고 '더 보기'가 끝났는지 판단하는 근거.
  totalCount: z.number(),
  // 이 품목의 시세가 시작된 날짜(한국 시간, "2026-12-23"). 서버가 그날까지의 이벤트를 빼고 보낸다. 시세가 한 번도
  // 없었으면 null이다. default는 이 필드가 없는 이전 서버의 응답도 읽기 위해서다.
  firstDataDate: z.string().nullable().default(null),
  iconUrl: z.string().nullable(),
  itemGroup: z.string().nullable(),
  roleGroup: roleGroupSchema.nullable(),
  events: z.array(eventImpactItemSchema),
})
export type EventImpact = z.infer<typeof eventImpactSchema>

// ---- 관리자 쓰기 DTO (Phase 15) ----
// zod 경계(D-05/06)를 관리자 쓰기 경로까지 넓힌 것. GET /api/admin/events의 GameEventResponse
// 원소(POST/PUT 반환값도 같다)다. 시점은 모두 UTC ISO '...Z' 문자열이고 표시할 때 formatKst를 쓴다.
// description은 null일 수 있다. eventTypeSchema를 다시 쓴다.
export const gameEventResponseSchema = z.object({
  id: z.number(),
  eventType: eventTypeSchema,
  title: z.string(),
  occurredAt: z.string(),
  description: z.string().nullable(),
  sourceUrl: z.string().nullable(), // 자동으로 등록한 이벤트가 읽은 공지. 직접 등록했으면 null
  createdAt: z.string(),
  updatedAt: z.string(),
})
export type GameEventResponse = z.infer<typeof gameEventResponseSchema>

export const gameEventsSchema = z.array(gameEventResponseSchema)
export type GameEvents = z.infer<typeof gameEventsSchema>

// POST/PUT 본문. 클라이언트가 정할 수 있는 4개 필드뿐이다. id/createdAt/updatedAt은 백엔드 엔티티가
// 찍으므로(엔티티가 아니라 GameEventRequest로 바인딩한다) 클라이언트가 보낼 수 없다.
export type AdminEventRequest = {
  eventType: EventType
  title: string
  occurredAt: string
  description?: string
}

// ---- 소식 패널 조회 DTO (Phase 17.2) ----
// GET /api/news: 백엔드 Redis 캐시에서 내주는 로스트아크 공식 이벤트 + 공지. 프론트는 이 백엔드
// 계약만 쓰고 로스트아크를 직접 호출하지 않는다(D-06). 필드는 실제 응답으로 확정한
// 스키마(17.2-NEWS-SPIKE-FINDINGS)를 옮긴 것이다: 이벤트는 제목/링크/기간/썸네일, 공지는
// 제목/링크/날짜/종류. 여기 있는 다른 DTO와 달리 이 날짜들은 원본의 ISO-8601 현지 시각(KST)
// 문자열이고 'Z' 오프셋이 없다. 그대로 잘라서 표시하고 formatKst를 쓰지 않는다(formatKst는 UTC로
// 보고 9시간을 더한다). 캐시가 아직 한 번도 채워지지 않았으면 updatedAt이 null이라 패널이 정직하게
// 빈 상태/로딩을 보여준다(D-07). type은 뜻을 따지지 않는 한글 분류 문자열(공지/점검/…)이며 중립
// 배지로 그린다. 값의 종류가 정해져 있지 않아 일부러 z.enum으로 두지 않았다.
export const newsEventSchema = z.object({
  title: z.string(),
  link: z.string(),
  startDate: z.string(),
  endDate: z.string(),
  thumbnail: z.string().nullable().optional(), // 표시 전용: 홈 이벤트 카드의 배너 이미지
})
export type NewsEvent = z.infer<typeof newsEventSchema>

export const newsNoticeSchema = z.object({
  title: z.string(),
  link: z.string(),
  date: z.string(),
  type: z.string(),
})
export type NewsNotice = z.infer<typeof newsNoticeSchema>

export const newsResponseSchema = z.object({
  events: z.array(newsEventSchema),
  notices: z.array(newsNoticeSchema),
  updatedAt: z.string().nullable(),
})
export type NewsResponse = z.infer<typeof newsResponseSchema>

// ---- 쿠폰 조회/쓰기 DTO (Phase 17.3) ----
// GET /api/coupons(공개, 미만료, 먼저 만료되는 것부터)와 GET /api/admin/coupons(관리자, 만료
// 포함)는 CouponResponse 원소를 반환한다. 다른 곳의 UTC '...Z' 시점과 달리 expiresAt은 날짜만 있는
// "YYYY-MM-DD" 문자열이다(백엔드 LocalDate, D-01). 잘라서 표시하고 formatKst는 절대 쓰지 않는다(UTC
// 시점으로 보고 9시간을 더한다). createdAt/updatedAt은 UTC '...Z'가 맞다.
export const couponSchema = z.object({
  id: z.number(),
  code: z.string(),
  reward: z.string(),
  // 기간. 둘 다 날짜만 있는 "YYYY-MM-DD"다(D-01). formatKst가 아니라 slice(0, 10)으로 표시한다.
  // startsAt은 null일 수 있다. V8 이전에 등록된 쿠폰에는 시작일이 없고, 지어내지 않는다.
  startsAt: z.string().nullable(),
  expiresAt: z.string(),
  createdAt: z.string(),
  updatedAt: z.string(),
})
export type Coupon = z.infer<typeof couponSchema>

export const couponsSchema = z.array(couponSchema)
export type Coupons = z.infer<typeof couponsSchema>

// POST/PUT 본문. 클라이언트가 정할 수 있는 필드뿐이다. id/createdAt/updatedAt은 백엔드 엔티티가
// 찍는다(엔티티가 아니라 CouponRequest로 바인딩한다). 날짜는 <input type="date"> 값인
// "YYYY-MM-DD"를 그대로 보낸다. KST↔UTC 변환이 없다(D-01). startsAt은 선택 값이고 null이면
// 지워진다(PUT은 부분 수정이 아니라 전체 교체다). startsAt이 expiresAt보다 늦으면 백엔드가 400으로
// 거절한다.
export type AdminCouponRequest = {
  code: string
  reward: string
  startsAt: string | null
  expiresAt: string
}

// ---- 거래소 검색 (아바타·모험의 서 실시간 조회) ----
// 백엔드 /api/market/{adventure,avatar}의 응답. 저장하지 않는 온디맨드 조회라 시계열 필드가 없다.
// currentMinPrice는 즉시구매 매물이 없으면 null — 값을 지어내지 않는다.
export const marketSearchItemSchema = z.object({
  id: z.number(),
  name: z.string(),
  grade: z.string(), // 일반|고급|희귀|영웅|전설|유물|고대|에스더 — 자유 문자열(등급 추가에 열려 있음)
  iconUrl: z.string(),
  currentMinPrice: z.number().nullable(),
  recentPrice: z.number().nullable(),
  yDayAvgPrice: z.number().nullable(),
  // 산 뒤에 다시 거래할 수 있는 횟수. 횟수를 따지지 않는 품목은 null이고, 이 값을 보내지 않던 서버의 응답에는 없다.
  tradeRemainCount: z.number().nullish(),
})
export type MarketSearchItem = z.infer<typeof marketSearchItemSchema>

export const marketSearchResponseSchema = z.object({
  pageNo: z.number(),
  pageSize: z.number(), // 아바타는 업스트림 고정 10, 모험의 서는 모아 온 전체 행 수
  totalCount: z.number(), // 총 페이지 계산용(이전/다음 + 번호)
  items: z.array(marketSearchItemSchema),
})
export type MarketSearchResponse = z.infer<typeof marketSearchResponseSchema>

// GET /api/market/classes — 직업 이름 배열
export const marketClassesSchema = z.array(z.string())
export type MarketClasses = z.infer<typeof marketClassesSchema>
