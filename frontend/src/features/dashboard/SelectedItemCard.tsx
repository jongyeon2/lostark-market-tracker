import { ChevronRight } from 'lucide-react'
import { Link } from 'react-router-dom'

import { ChangeRate } from '@/features/_shared/ChangeRate'
import { itemLabel, shortTradeConditionLabel } from '@/features/_shared/itemLabel'
import type { PriceRow } from '@/features/_shared/priceRows'
import { formatKstShort } from '@/lib/formatKst'
import { cn } from '@/lib/utils'

import { TrendChart } from './TrendChart'

/** 고른 품목의 가격과 7일 그래프. 넓은 화면에서는 표 옆 카드로, 휴대폰에서는 누른 줄 아래(주문서는 표 아래)에 놓인다. */
export function SelectedItemCard({
  row,
  variants,
  onVariant,
  onShowImpact,
  className,
}: {
  row: PriceRow
  /** 거래 조건만 다른 같은 이름의 품목들. 거래 조건이 없는 품목은 자기 하나. */
  variants: PriceRow[]
  onVariant: (id: number) => void
  onShowImpact: (button: HTMLElement) => void
  className?: string
}) {
  const { item, price, stale } = row
  return (
    <section className={cn('bg-card rounded-2xl border p-5 lg:p-6', className)} aria-label="고른 품목">
      <div className="flex items-start justify-between gap-3">
        <h2 className="font-medium break-keep">{itemLabel({ ...item, tradeRemainCount: null })}</h2>
        <Link
          to={`/timeline?item=${item.id}`}
          className="text-muted-foreground hover:text-foreground focus-visible:ring-ring flex shrink-0 items-center rounded text-sm leading-6 focus-visible:ring-2 focus-visible:outline-none"
        >
          타임라인
          <ChevronRight className="size-4" aria-hidden="true" />
        </Link>
      </div>
      {item.tradeRemainCount !== null && (
        <TradeConditionButtons variants={variants} selectedId={item.id} onSelect={onVariant} />
      )}
      {price === null ? (
        <p className="text-muted-foreground py-8 text-sm">아직 거래소에서 확인된 가격이 없어요.</p>
      ) : (
        <>
          <p className="mt-1 flex flex-wrap items-baseline gap-x-3">
            <span>
              <span className="text-3xl font-bold tabular-nums">{price.minPrice.toLocaleString('ko-KR')}</span>
              <span className="ml-1">골드</span>
            </span>
            {!stale && <ChangeRate rate={price.changeRate} />}
          </p>
          {stale && (
            <p className="text-muted-foreground mt-1 text-sm">
              {formatKstShort(price.collectedAt)} 가격이에요. 그 뒤로는 확인된 가격이 없어요.
            </p>
          )}
          <div className="mt-4">
            <TrendChart price={price} />
          </div>
        </>
      )}
      <button
        type="button"
        onClick={(e) => onShowImpact(e.currentTarget)}
        className="bg-muted hover:bg-border focus-visible:ring-ring mt-4 h-11 w-full rounded-xl text-sm font-semibold transition-colors focus-visible:ring-2 focus-visible:outline-none"
      >
        이벤트 전후 변화 보기
      </button>
    </section>
  )
}

/** 거래 조건 바꾸기. 누르면 카드의 가격과 그래프가 그 조건의 것으로 바뀐다. */
function TradeConditionButtons({
  variants,
  selectedId,
  onSelect,
}: {
  variants: PriceRow[]
  selectedId: number
  onSelect: (id: number) => void
}) {
  return (
    <div role="group" aria-label="구매 후 거래 가능 횟수" className="bg-muted mt-3 mb-4 flex gap-1 rounded-xl p-1">
      {variants.map(({ item }) => {
        const active = item.id === selectedId
        return (
          <button
            key={item.id}
            type="button"
            aria-pressed={active}
            onClick={() => onSelect(item.id)}
            className={cn(
              'focus-visible:ring-ring h-10 flex-1 rounded-lg text-sm font-semibold transition-colors focus-visible:ring-2 focus-visible:outline-none',
              active ? 'bg-primary text-primary-foreground' : 'hover:bg-border',
            )}
          >
            {shortTradeConditionLabel(item.tradeRemainCount ?? 0)}
          </button>
        )
      })}
    </div>
  )
}
