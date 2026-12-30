import type { TrackedItem } from '@/lib/schemas'

/*
  품목의 화면 이름 = displayName + 거래 조건 접미사(V11). 2부 마력 주입 주문서·에스더의 기운은 같은 Id·같은 이름이
  거래 조건(TradeRemainCount)별로 따로 추적되므로, 이름만 보여주면 카드 세 장이 똑같이 보인다. 접미사는 인게임
  거래소 표기를 그대로 쓴다(docs/renewal/part2-domain.md §5): 0 = 구매 후 거래 불가, n = 구매 시 거래 n회 가능.
  거래 조건이 없는 일반 품목(null)은 displayName 그대로다. 보석은 "10레벨 광휘의 보석"을 "10레벨 보석"으로 줄인다.
*/
export function tradeConditionLabel(tradeRemainCount: number | null): string | null {
  if (tradeRemainCount === null) return null
  return tradeRemainCount === 0 ? '구매 후 거래 불가' : `구매 시 거래 ${tradeRemainCount}회 가능`
}

/** 표의 열 제목처럼 좁은 곳에 쓰는 짧은 거래 조건. */
export function shortTradeConditionLabel(tradeRemainCount: number): string {
  return tradeRemainCount === 0 ? '거래 불가' : `거래 ${tradeRemainCount}회`
}

export function itemLabel(item: Pick<TrackedItem, 'displayName' | 'tradeRemainCount'>): string {
  const name = shortName(item.displayName)
  const condition = tradeConditionLabel(item.tradeRemainCount)
  return condition === null ? name : `${name} [${condition}]`
}

/** 같은 분류 안에서 쓰는 이름. 보석끼리 모아 보여 줄 때는 "10레벨"만으로 충분하다. */
export function labelInCategory(item: Pick<TrackedItem, 'displayName' | 'tradeRemainCount'>): string {
  return itemLabel(item).replace(/^(\d+레벨) 보석$/, '$1')
}

function shortName(displayName: string): string {
  return displayName.replace(/^(\d+레벨) \S+의 보석$/, '$1 보석')
}
