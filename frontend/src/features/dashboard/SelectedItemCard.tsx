import { ChevronRight } from 'lucide-react'
import { Link } from 'react-router-dom'

import { ChangeRate } from '@/features/_shared/ChangeRate'
import { itemLabel } from '@/features/_shared/itemLabel'
import type { PriceRow } from '@/features/_shared/priceRows'
import { formatKstShort } from '@/lib/formatKst'
import { cn } from '@/lib/utils'

import { TrendChart } from './TrendChart'

/** 고른 품목의 가격과 7일 그래프. 넓은 화면에서는 표 옆 카드로, 휴대폰에서는 누른 줄 아래(주문서는 표 아래)에 놓인다. */
export function SelectedItemCard({
  row,
  onShowImpact,
  className,
}: {
  row: PriceRow
  onShowImpact: (button: HTMLElement) => void
  className?: string
}) {
  const { item, price, stale } = row
  return (
    <section className={cn('bg-card rounded-2xl border p-5 lg:p-6', className)} aria-label="고른 품목">
      <div className="flex items-start justify-between gap-3">
        <h2 className="font-medium break-keep">{itemLabel(item)}</h2>
        <Link
          to={`/timeline?item=${item.id}`}
          className="text-muted-foreground hover:text-foreground focus-visible:ring-ring flex shrink-0 items-center rounded text-sm leading-6 focus-visible:ring-2 focus-visible:outline-none"
        >
          타임라인
          <ChevronRight className="size-4" aria-hidden="true" />
        </Link>
      </div>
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
