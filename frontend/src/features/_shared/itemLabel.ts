import type { TrackedItem } from '@/lib/schemas'

/*
  품목의 화면 이름 = displayName + 거래 조건 접미사(V11). 2부 마력 주입 주문서·에스더의 기운은 같은 Id·같은 이름이
  거래 조건(TradeRemainCount)별로 따로 추적되므로, 이름만 보여주면 카드 세 장이 똑같이 보인다. 접미사는 인게임
  거래소 표기를 그대로 쓴다(docs/renewal/part2-domain.md §5): 0 = 구매 후 거래 불가, n = 구매 시 거래 n회 가능.
  거래 조건이 없는 일반 품목(null)은 displayName 그대로다.
*/
export function tradeConditionLabel(tradeRemainCount: number | null): string | null {
  if (tradeRemainCount === null) return null
  return tradeRemainCount === 0 ? '구매 후 거래 불가' : `구매 시 거래 ${tradeRemainCount}회 가능`
}

export function itemLabel(item: Pick<TrackedItem, 'displayName' | 'tradeRemainCount'>): string {
  const condition = tradeConditionLabel(item.tradeRemainCount)
  return condition === null ? item.displayName : `${item.displayName} [${condition}]`
}
