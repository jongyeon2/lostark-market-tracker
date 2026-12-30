import type { PriceRow } from './priceRows'

/*
  주문서와 에스더의 기운은 이름이 같고 거래 조건만 다른 품목이 여러 개 있다. 타임라인의 목록에서는 이름 하나로 묶고,
  고른 뒤에 버튼으로 거래 조건을 바꾼다. 홈의 고른 품목 카드에도 같은 버튼이 있다.
*/
export function variantsOf(rows: readonly PriceRow[], row: PriceRow): PriceRow[] {
  if (row.item.tradeRemainCount === null) return [row]
  return rows
    .filter((r) => r.item.displayName === row.item.displayName && r.item.tradeRemainCount !== null)
    .sort((a, b) => (a.item.tradeRemainCount ?? 0) - (b.item.tradeRemainCount ?? 0))
}

/** 지금 가장 싼 것. 옛날 가격은 지금 가격이 하나도 없을 때만 쓴다. */
export function cheapestOf(rows: readonly PriceRow[]): PriceRow | null {
  const priced = rows.filter((r) => r.price !== null)
  const fresh = priced.filter((r) => !r.stale)
  const candidates = fresh.length > 0 ? fresh : priced.length > 0 ? priced : rows
  return candidates.reduce<PriceRow | null>(
    (best, r) => (best === null || (r.price?.minPrice ?? 0) < (best.price?.minPrice ?? 0) ? r : best),
    null,
  )
}

/** 이름마다 하나씩(가장 싼 거래 조건), 이름순으로. 숫자는 크기로 비교해 7레벨이 10레벨보다 앞에 온다. */
export function groupByName(rows: readonly PriceRow[]): PriceRow[] {
  const groups = new Map<string, PriceRow[]>()
  for (const row of rows) {
    const { displayName } = row.item
    groups.set(displayName, [...(groups.get(displayName) ?? []), row])
  }
  return [...groups.values()]
    .flatMap((group) => cheapestOf(group) ?? [])
    .sort((a, b) => a.item.displayName.localeCompare(b.item.displayName, 'ko', { numeric: true }))
}
