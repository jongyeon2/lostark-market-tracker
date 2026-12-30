import { addDays, kstDateOf } from '@/lib/formatKst'
import type { EventPoint, PriceSummary, Timeline } from '@/lib/schemas'

/** 한국 날짜 하루의 값. 최저가는 우리가 10분마다 모은 값이고 평균 거래가는 게임이 알려 주는 값이라 섞지 않는다. */
export interface DailyPrice {
  day: string
  /** 그날 모은 최저가의 평균. 오늘은 지금 가격. */
  min: number | null
  /** 그날 거래된 가격의 평균. */
  avg: number | null
}

/*
  서버가 준 시세를 하루에 하나씩으로 묶는다. 서버는 기간에 따라 10분, 1시간, 하루 단위로 다르게 주지만, 묶음마다 몇 개를
  평균했는지(sampleCount)가 있어 어느 단위로 와도 같은 하루 평균이 나온다.
*/
export function buildDailyPrices(
  { snapshots, backfill }: Pick<Timeline, 'snapshots' | 'backfill'>,
  current: PriceSummary | null,
  today: string,
): DailyPrice[] {
  const days = new Map<string, DailyPrice>()
  const dayOf = (day: string) => {
    const found = days.get(day) ?? { day, min: null, avg: null }
    days.set(day, found)
    return found
  }

  const totals = new Map<string, { sum: number; count: number }>()
  for (const s of snapshots) {
    const day = kstDateOf(s.collectedAt)
    const total = totals.get(day) ?? { sum: 0, count: 0 }
    const count = s.sampleCount ?? 1
    totals.set(day, { sum: total.sum + s.minPrice * count, count: total.count + count })
  }
  for (const [day, { sum, count }] of totals) dayOf(day).min = sum / count

  // 오늘은 아직 끝나지 않아 평균 대신 지금 가격을 쓴다. 그래야 그래프의 끝이 위에 적힌 가격과 같다.
  if (current !== null && kstDateOf(current.collectedAt) === today) dayOf(today).min = current.minPrice

  // 하루에 두 값이 오면 이벤트 비교(서버)와 같은 규칙으로 DETAIL_STATS를 쓴다. 0은 거래가 없던 날이다.
  for (const b of backfill) {
    if (b.avgPrice <= 0) continue
    const row = dayOf(b.statDate)
    if (row.avg === null || b.source === 'DETAIL_STATS') row.avg = b.avgPrice
  }

  return [...days.values()].sort((a, b) => a.day.localeCompare(b.day))
}

function rateOf(before: number | null | undefined, after: number | null | undefined): number | null {
  return before && after ? after / before - 1 : null
}

/** 100골드보다 싼 품목은 소수 첫째 자리까지 적는다. 3.8골드와 2.9골드를 4와 3으로 적으면 차이가 부풀려진다. */
export function formatGold(price: number): string {
  return price.toLocaleString('ko-KR', { maximumFractionDigits: price < 100 ? 1 : 0 })
}

export interface BigMove {
  day: string
  before: number
  after: number
  rate: number
}

// 이보다 적게 움직인 날은 "크게 움직였다"고 하지 않는다.
const BIG_MOVE_RATE = 0.05

/*
  전날보다 평균 거래가가 가장 크게 바뀐 날 3개를 날짜순으로. 옆의 "이벤트 전후 변화"와 같은 가격으로 비교해야 같은 날의
  등락이 서로 다르지 않다. 오늘은 아직 끝나지 않아 뺀다. 이틀 이어진 가격이 없어 비교하지 못하면 null.
*/
export function findBigMoves(
  prices: readonly DailyPrice[],
  { from, to }: { from: string; to: string },
  today: string,
): BigMove[] | null {
  const avgOf = new Map(prices.map((p) => [p.day, p.avg]))
  const moves = prices.flatMap(({ day, avg }) => {
    const before = avgOf.get(addDays(day, -1))
    const rate = rateOf(before, avg)
    if (day < from || day > to || day >= today || !before || !avg || rate === null) return []
    return [{ day, before, after: avg, rate }]
  })
  if (moves.length === 0) return null
  return moves
    .filter((move) => Math.abs(move.rate) >= BIG_MOVE_RATE)
    .sort((a, b) => Math.abs(b.rate) - Math.abs(a.rate))
    .slice(0, 3)
    .sort((a, b) => a.day.localeCompare(b.day))
}

export interface EventChange {
  day: string
  event: EventPoint
  /** 이벤트 전날의 평균 거래가와 비교한 그날의 등락. 비교할 가격이 없으면 null. */
  sameDay: number | null
  /** 같은 전날과 비교한 7일 뒤의 등락. 그날이 아직 끝나지 않았으면 'pending'. */
  weekLater: number | null | 'pending'
}

/*
  이벤트 전날, 당일, 7일 뒤를 모두 평균 거래가로 비교한다. 최저가는 2026년 7월부터만 있고 수요일 점검 때 비어 있어, 점검과
  함께 오는 패치를 비교하지 못한다. 홈의 "이벤트 전후 변화"도 점검 때문에 최저가가 없으면 평균 거래가로 비교하므로,
  수요일 패치의 당일 값은 홈과 같다.

  시세가 시작된 날까지의 이벤트는 비교할 이전 가격이 없으므로 뺀다(홈과 같은 기준). 시세는 하루 앞부터 받으므로 맨 앞의
  날짜가 기간 안에 있으면 그날이 시세가 시작된 날이다.
*/
export function compareEvents(
  events: readonly EventPoint[],
  prices: readonly DailyPrice[],
  { from, to }: { from: string; to: string },
  today: string,
): EventChange[] {
  if (prices.length === 0) return []
  const firstDay = prices[0].day
  const avgOf = new Map(prices.map((p) => [p.day, p.avg]))
  return events
    .map((event) => ({ event, day: kstDateOf(event.occurredAt) }))
    .filter(({ day }) => day >= from && day <= to && day > firstDay)
    .map(({ event, day }): EventChange => {
      const before = avgOf.get(addDays(day, -1))
      const weekLater = addDays(day, 7)
      return {
        event,
        day,
        sameDay: rateOf(before, avgOf.get(day)),
        weekLater: weekLater >= today ? 'pending' : rateOf(before, avgOf.get(weekLater)),
      }
    })
    .sort((a, b) => b.day.localeCompare(a.day))
}
