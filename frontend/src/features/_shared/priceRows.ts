import { categoryIdOf, deriveCategories } from '@/features/_shared/categories'
import { itemLabel } from '@/features/_shared/itemLabel'
import { toEpochMs } from '@/lib/formatKst'
import type { PriceSummary, TrackedItem } from '@/lib/schemas'

/** 시세 표의 한 줄. 가격이 한 번도 없던 품목은 price가 null이다. */
export interface PriceRow {
  item: TrackedItem
  price: PriceSummary | null
  /** 다른 품목은 새로 모였는데 이 품목만 옛날 가격이면 true. */
  stale: boolean
}

// 수집은 10분마다 한다. 한두 번 빠진 것은 흔하므로 1시간 넘게 뒤처졌을 때만 옛날 가격으로 본다.
const STALE_MS = 60 * 60 * 1000

/*
  지금 시각이 아니라 "가장 최근에 모인 품목"과 비교한다. 게임 점검 때는 모든 품목이 함께 멈추는데, 그때 지금 시각과
  비교하면 모든 줄에 표시가 붙어 정작 한 품목만 멈춘 경우를 알아볼 수 없다. 전체가 멈춘 것은 표 위의 수집 시각으로 보인다.
*/
export function buildPriceRows(items: readonly TrackedItem[], summaries: readonly PriceSummary[]): PriceRow[] {
  const byId = new Map(summaries.map((s) => [s.itemId, s]))
  const newest = Math.max(...summaries.map((s) => toEpochMs(s.collectedAt)))
  return items.map((item) => {
    const price = byId.get(item.id) ?? null
    return { item, price, stale: price !== null && newest - toEpochMs(price.collectedAt) > STALE_MS }
  })
}

/** 비싼 것부터. 가격이 없는 품목은 맨 뒤로 간다. */
export function byPriceDesc(a: PriceRow, b: PriceRow): number {
  return (b.price?.minPrice ?? -1) - (a.price?.minPrice ?? -1)
}

/** 보이는 줄 가운데 가장 최근에 모은 시각. 가격이 하나도 없으면 null. */
export function latestCollectedAt(rows: readonly PriceRow[]): string | null {
  return rows.reduce<string | null>((latest, { price }) => {
    if (price === null) return latest
    return latest === null || toEpochMs(price.collectedAt) > toEpochMs(latest) ? price.collectedAt : latest
  }, null)
}

const withoutSpaces = (text: string) => text.replace(/\s+/g, '').toLowerCase()

/*
  검색어를 띄어쓰기로 나눠, 모든 낱말이 이름이나 분류에 들어 있는 품목을 찾는다. "3등급 반지"처럼 떨어진 낱말도,
  "예리한둔기"처럼 붙여 쓴 이름도 찾는다.
*/
export function searchRows(rows: readonly PriceRow[], query: string): PriceRow[] {
  const words = query.trim().split(/\s+/).map(withoutSpaces)
  const categoryLabels = new Map(deriveCategories(rows.map((r) => r.item)).map((c) => [c.id, c.label]))
  return rows.filter(({ item }) => {
    const category = categoryLabels.get(categoryIdOf(item) ?? '') ?? ''
    const text = withoutSpaces(`${item.displayName}|${itemLabel(item)}|${category}`)
    return words.every((word) => text.includes(word))
  })
}
