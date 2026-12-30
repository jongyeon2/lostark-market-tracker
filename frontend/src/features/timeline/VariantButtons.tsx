import type { PriceRow } from '@/features/_shared/priceRows'
import { cheapestOf } from '@/features/_shared/variants'
import { formatKstShort } from '@/lib/formatKst'
import { cn } from '@/lib/utils'

/** 거래 조건 바꾸기. 조건마다 가격이 다르므로 가장 싼 것과의 차이를 함께 보여 준다. */
export function VariantButtons({
  variants,
  selectedId,
  priceFailed,
  onSelect,
}: {
  variants: PriceRow[]
  selectedId: number
  priceFailed: boolean
  onSelect: (id: number) => void
}) {
  const cheapest = cheapestOf(variants)?.price?.minPrice ?? null
  return (
    <div>
      <h3 className="text-sm font-semibold">구매 후 거래 가능 횟수</h3>
      <div className={cn('mt-2 grid gap-2 sm:gap-3', variants.length === 2 ? 'sm:grid-cols-2' : 'sm:grid-cols-3')}>
        {variants.map((row) => {
          const active = row.item.id === selectedId
          return (
            <button
              key={row.item.id}
              type="button"
              aria-pressed={active}
              onClick={() => onSelect(row.item.id)}
              className={cn(
                'focus-visible:ring-ring grid grid-cols-[1fr_auto] items-center gap-x-2 rounded-xl border-2 px-4 py-2 text-left transition-colors focus-visible:ring-2 focus-visible:outline-none sm:py-3',
                active ? 'border-primary bg-selected' : 'hover:bg-muted',
              )}
            >
              <span className={cn('font-semibold', active && 'text-primary')}>
                {row.item.tradeRemainCount === 0 ? '거래 불가' : `${row.item.tradeRemainCount}회`}
              </span>
              {/* 휴대폰은 버튼을 한 줄씩 쌓고 가격을 오른쪽에 둔다. 셋을 나란히 놓으면 천만 골드가 칸을 넘는다. */}
              <span className="row-span-2 text-lg font-bold tabular-nums sm:row-span-1">
                {row.price?.minPrice.toLocaleString('ko-KR')}
              </span>
              <span className="text-muted-foreground text-sm break-keep sm:col-span-2">{priceFailed ? '불러오지 못했어요' : priceNote(row, cheapest)}</span>
            </button>
          )
        })}
      </div>
    </div>
  )
}

function priceNote({ price, stale }: PriceRow, cheapest: number | null): string {
  if (price === null || cheapest === null) return '확인된 가격 없음'
  if (stale) return `${formatKstShort(price.collectedAt)} 가격`
  const extra = price.minPrice - cheapest
  return extra <= 0 ? '가장 저렴해요' : `가장 싼 것보다 +${extra.toLocaleString('ko-KR')}`
}
