import type { ReactNode } from 'react'

import { ChangeRate } from '@/features/_shared/ChangeRate'
import { itemLabel, shortTradeConditionLabel } from '@/features/_shared/itemLabel'
import { PillButton } from '@/features/_shared/PillButton'
import type { PriceRow } from '@/features/_shared/priceRows'
import { isCell, SCROLL_PARTS, SCROLL_TRADE_COUNTS } from '@/features/_shared/scrollGrid'
import { formatKstShort } from '@/lib/formatKst'
import { cn } from '@/lib/utils'

/** 주문서 시세: 등급을 고르면 부위 3 × 거래 조건 3 = 9개 가격을 한 표로 보여 준다. */
export function ScrollPriceGrid({
  rows,
  grades,
  grade,
  selectedId,
  detail,
  onGrade,
  onSelect,
}: {
  rows: PriceRow[]
  grades: number[]
  grade: number
  selectedId: number | null
  detail: ReactNode | null
  onGrade: (grade: number) => void
  onSelect: (id: number) => void
}) {
  return (
    <div className="md:px-6 md:pb-6">
      <div className="mb-4 grid grid-cols-5 gap-1.5 sm:flex sm:gap-2" role="group" aria-label="주문서 등급">
        {grades.map((g) => (
          <PillButton key={g} active={g === grade} onClick={() => onGrade(g)} className="max-sm:px-0 max-sm:text-sm">
            {g}등급
          </PillButton>
        ))}
      </div>
      <table className="w-full table-fixed border-separate border-spacing-1 sm:border-spacing-2">
        <thead className="text-muted-foreground text-sm">
          <tr>
            <th scope="col" className="w-14 pb-1 text-left font-normal sm:w-20">부위</th>
            {SCROLL_TRADE_COUNTS.map((count) => (
              <th key={count} scope="col" className="pb-1 font-normal">
                {shortTradeConditionLabel(count)}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {SCROLL_PARTS.map((part) => (
            <tr key={part}>
              <th scope="row" className="text-left font-medium">{part}</th>
              {SCROLL_TRADE_COUNTS.map((count) => {
                const row = rows.find((r) => isCell(r, grade, part, count))
                return (
                  <td key={count} className="h-px p-0">
                    {row && <ScrollCell row={row} selected={row.item.id === selectedId} onSelect={onSelect} />}
                  </td>
                )
              })}
            </tr>
          ))}
        </tbody>
      </table>
      {detail !== null && <div className="mt-4">{detail}</div>}
    </div>
  )
}

function ScrollCell({ row, selected, onSelect }: { row: PriceRow; selected: boolean; onSelect: (id: number) => void }) {
  const { item, price, stale } = row
  return (
    <button
      type="button"
      aria-pressed={selected}
      onClick={() => onSelect(item.id)}
      className={cn(
        'focus-visible:ring-ring flex h-full min-h-18 w-full cursor-pointer flex-col items-center justify-center rounded-xl border-2 px-1 py-2 transition-colors',
        'focus-visible:ring-2 focus-visible:outline-none',
        selected ? 'border-primary bg-selected' : 'bg-muted hover:bg-border border-transparent',
      )}
    >
      <span className="sr-only">{itemLabel(item)}</span>
      {price === null ? (
        <span className="text-muted-foreground text-sm">가격 없음</span>
      ) : (
        <>
          <span className="text-sm font-bold tabular-nums sm:text-lg">{price.minPrice.toLocaleString('ko-KR')}</span>
          {stale ? (
            <span className="text-muted-foreground text-xs break-keep">{formatKstShort(price.collectedAt)} 가격</span>
          ) : (
            <ChangeRate rate={price.changeRate} className="text-xs sm:text-sm" />
          )}
        </>
      )}
    </button>
  )
}
