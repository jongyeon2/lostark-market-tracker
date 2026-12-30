import { Fragment, useState, type ReactNode } from 'react'

import { ChangeRate } from '@/features/_shared/ChangeRate'
import { ItemIcon } from '@/features/_shared/ItemIcon'
import { labelInCategory, itemLabel, tradeConditionLabel } from '@/features/_shared/itemLabel'
import type { PriceRow } from '@/features/_shared/priceRows'
import { formatKstShort } from '@/lib/formatKst'
import { cn } from '@/lib/utils'

import { Sparkline } from './Sparkline'

// 처음에 보여 줄 줄 수. 넓은 화면에서 옆 카드들과 높이가 비슷해지는 개수다.
const COLLAPSED_ROWS = 8

/*
  시세 표. 휴대폰에서는 열 두 개(품목, 최저가)만 남기고 등락을 가격 아래에 붙인다.
  줄 어디를 눌러도 품목이 골라진다. 키보드와 화면 낭독기를 위해 이름은 버튼으로 두고, 버튼을 누른 것도 줄로 전달되므로
  처리는 줄에서 한 번만 한다.
*/
export function PriceTable({
  rows,
  inCategory,
  selectedId,
  expandable,
  detail,
  onSelect,
  onSelectedHidden,
}: {
  rows: PriceRow[]
  /** 한 분류만 보는 중이면 true. 여러 분류가 섞이는 검색 결과에서는 이름을 줄이지 않는다. */
  inCategory: boolean
  selectedId: number | null
  /** 줄을 누르면 그 아래가 펼쳐지는 화면(휴대폰)이면 true. */
  expandable: boolean
  /** 고른 줄 바로 아래에 펼칠 내용. 펼치지 않으면 null. */
  detail: ReactNode | null
  onSelect: (id: number, line: HTMLElement) => void
  /** 목록을 접어서 고른 줄이 보이지 않게 됐을 때. */
  onSelectedHidden: () => void
}) {
  const [expanded, setExpanded] = useState(false)
  const firstRows = rows.slice(0, COLLAPSED_ROWS)
  const visible = expanded ? rows : firstRows

  function toggleExpanded() {
    if (expanded && selectedId !== null && !firstRows.some((r) => r.item.id === selectedId)) onSelectedHidden()
    setExpanded(!expanded)
  }

  return (
    <>
      <table className="w-full">
        <thead className="text-muted-foreground text-sm max-md:sr-only">
          <tr className="border-b">
            <th scope="col" className="pb-3 text-left font-normal md:pl-6">품목</th>
            <th scope="col" className="pb-3 text-right font-normal">최저가</th>
            <th scope="col" className="pb-3 pl-4 text-right font-normal whitespace-nowrap max-md:hidden">24시간 전 대비</th>
            <th scope="col" className="pr-6 pb-3 pl-4 text-right font-normal max-md:hidden">최근 7일</th>
          </tr>
        </thead>
        <tbody>
          {visible.map((row) => {
            const { item, price, stale } = row
            const selected = item.id === selectedId
            const open = selected && detail !== null
            const condition = tradeConditionLabel(item.tradeRemainCount)
            // 등락은 마지막 가격을 기준으로 계산되므로, 옛날 가격이면 "지금 24시간 전 대비"가 아니다.
            const rate = price === null || stale ? null : price.changeRate
            return (
              <Fragment key={item.id}>
                <tr
                  onClick={(e) => onSelect(item.id, e.currentTarget)}
                  className={cn(
                    'cursor-pointer border-b transition-colors',
                    selected ? 'md:bg-selected' : 'hover:bg-muted/60',
                    open && 'border-b-0',
                  )}
                >
                  <td className="py-3 md:pl-6">
                    <div className="flex items-center gap-3">
                      <ItemIcon iconUrl={item.iconUrl} roleGroup={item.roleGroup} />
                      <div className="min-w-0">
                        <button
                          type="button"
                          aria-pressed={expandable ? undefined : selected}
                          aria-expanded={expandable ? open : undefined}
                          className="focus-visible:ring-ring cursor-pointer rounded text-left font-medium break-keep focus-visible:ring-2 focus-visible:outline-none"
                        >
                          {condition !== null ? item.displayName : inCategory ? labelInCategory(item) : itemLabel(item)}
                        </button>
                        {condition !== null && <p className="text-muted-foreground text-xs">{condition}</p>}
                        {stale && price && (
                          <p className="text-muted-foreground text-xs">{formatKstShort(price.collectedAt)} 가격</p>
                        )}
                      </div>
                    </div>
                  </td>
                  <td className="py-3 pl-3 text-right">
                    {price === null ? (
                      <span className="text-muted-foreground text-sm">가격 없음</span>
                    ) : (
                      <span className="text-lg font-bold tabular-nums md:text-base">
                        {price.minPrice.toLocaleString('ko-KR')}
                      </span>
                    )}
                    {rate !== null && (
                      <div className="text-sm md:hidden">
                        <ChangeRate rate={rate} />
                      </div>
                    )}
                  </td>
                  <td className="py-3 pl-4 text-right max-md:hidden">
                    <ChangeRate rate={rate} />
                  </td>
                  <td className="py-3 pr-6 pl-4 text-right max-md:hidden">{price && <Sparkline price={price} />}</td>
                </tr>
                {open && (
                  <tr className="border-b">
                    <td colSpan={4} className="pb-4 md:px-6">{detail}</td>
                  </tr>
                )}
              </Fragment>
            )
          })}
        </tbody>
      </table>
      {rows.length > COLLAPSED_ROWS && (
        <button
          type="button"
          aria-expanded={expanded}
          onClick={toggleExpanded}
          className="hover:bg-muted/60 focus-visible:ring-ring h-14 w-full text-sm font-semibold transition-colors focus-visible:ring-2 focus-visible:outline-none focus-visible:ring-inset"
        >
          {expanded ? '접기' : `${rows.length}개 모두 보기`}
        </button>
      )}
    </>
  )
}
