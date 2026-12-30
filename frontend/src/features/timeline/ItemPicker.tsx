import { useMemo, useRef, useState, type ReactNode } from 'react'
import { flushSync } from 'react-dom'
import { ChevronDown, Search } from 'lucide-react'

import { categoryIdOf, deriveCategories } from '@/features/_shared/categories'
import { itemLabel, labelInCategory } from '@/features/_shared/itemLabel'
import { searchRows, type PriceRow } from '@/features/_shared/priceRows'
import { fitsGrid, parseScroll, SCROLL_CATEGORY_ID, SCROLL_PARTS, scrollGrades } from '@/features/_shared/scrollGrid'
import { cheapestOf, groupByName } from '@/features/_shared/variants'
import { cn } from '@/lib/utils'

/** 품목 고르기: 검색, 분류, 이름 목록. 주문서는 이름 대신 등급 × 부위 표로 고른다. */
export function ItemPicker({
  rows,
  selected,
  onSelect,
  onCategory,
}: {
  rows: PriceRow[]
  selected: PriceRow
  onSelect: (id: number) => void
  /** 분류를 바꿨을 때. 그 분류의 첫 품목을 바로 보여 주되, 휴대폰에서는 이어서 고를 수 있게 목록을 열어 둔다. */
  onCategory: (firstItemId: number) => void
}) {
  const [query, setQuery] = useState('')
  const browseRef = useRef<HTMLDivElement>(null)
  const categories = useMemo(() => deriveCategories(rows.map((r) => r.item)), [rows])
  const searching = query.trim() !== ''
  const categoryId = categoryIdOf(selected.item)
  const inCategory = rows.filter((r) => categoryIdOf(r.item) === categoryId)
  const found = searching ? groupByName(searchRows(rows, query)) : []

  function select(id: number) {
    if (searching) {
      // 검색 결과가 사라지면서 누른 줄도 없어지므로, 키보드 초점을 그 자리에 다시 나타나는 분류와 목록으로 옮긴다.
      flushSync(() => setQuery(''))
      browseRef.current?.focus()
    }
    onSelect(id)
  }

  function changeCategory(id: string) {
    const names = groupByName(rows.filter((r) => categoryIdOf(r.item) === id))
    // 주문서는 표의 첫 칸(목걸이)을 고른다. 이름순이면 귀걸이가 먼저 온다.
    const first = names.find((r) => parseScroll(r.item)?.part === SCROLL_PARTS[0]) ?? names[0]
    onCategory(first.item.id)
  }

  return (
    <div className="space-y-2">
      <div className="relative">
        <Search className="text-muted-foreground pointer-events-none absolute top-1/2 left-3.5 size-4.5 -translate-y-1/2" aria-hidden="true" />
        <input
          type="search"
          aria-label="품목 이름 검색"
          placeholder="품목 이름 검색"
          autoComplete="off"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          className="bg-muted placeholder:text-muted-foreground focus-visible:ring-ring h-11 w-full rounded-xl pr-3 pl-10.5 outline-none focus-visible:ring-2"
        />
      </div>
      {searching ? (
        <>
          <p className="text-muted-foreground px-3 pt-1 text-sm" aria-live="polite">
            {found.length > 0 ? `${found.length}개를 찾았어요` : '맞는 품목이 없어요. 다른 이름으로 찾아보세요.'}
          </p>
          <NameList rows={found} selected={selected} label={(r) => itemLabel({ ...r.item, tradeRemainCount: null })} onSelect={select} />
        </>
      ) : (
        <div ref={browseRef} tabIndex={-1} role="group" aria-label="분류와 품목 목록" className="space-y-2 outline-none">
          <div className="relative">
            <select
              aria-label="분류"
              value={categoryId ?? ''}
              onChange={(e) => changeCategory(e.target.value)}
              className="bg-card focus-visible:ring-ring h-11 w-full appearance-none rounded-xl border pr-10 pl-3.5 font-semibold outline-none focus-visible:ring-2"
            >
              {categoryId === null && <option value="">분류 없음</option>}
              {categories.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.label} {c.count}
                </option>
              ))}
            </select>
            <ChevronDown className="pointer-events-none absolute top-1/2 right-3.5 size-4 -translate-y-1/2" aria-hidden="true" />
          </div>
          {categoryId === SCROLL_CATEGORY_ID && fitsGrid(inCategory) ? (
            <ScrollGrid rows={inCategory} selected={selected} onSelect={select} />
          ) : (
            <NameList rows={groupByName(inCategory)} selected={selected} label={shortName} onSelect={select} />
          )}
        </div>
      )}
    </div>
  )
}

/** 분류 안에서는 "유물 원한 각인서"를 "원한"으로 줄여도 알아볼 수 있다. */
function shortName({ item }: PriceRow): string {
  return labelInCategory({ ...item, tradeRemainCount: null }).replace(/^유물 (.+) 각인서$/, '$1')
}

function NameList({
  rows,
  selected,
  label,
  onSelect,
}: {
  rows: PriceRow[]
  selected: PriceRow
  label: (row: PriceRow) => string
  onSelect: (id: number) => void
}) {
  return (
    <ul className="space-y-0.5">
      {rows.map((row) => {
        const active = row.item.displayName === selected.item.displayName
        return (
          <li key={row.item.id}>
            <button
              type="button"
              aria-current={active || undefined}
              onClick={() => onSelect(row.item.id)}
              className={cn(
                'focus-visible:ring-ring min-h-11 w-full rounded-xl px-3 py-2 text-left font-medium break-keep transition-colors focus-visible:ring-2 focus-visible:outline-none',
                active ? 'bg-selected text-primary font-semibold' : 'hover:bg-muted',
              )}
            >
              {label(row)}
            </button>
          </li>
        )
      })}
    </ul>
  )
}

/** 마력 주입 주문서: 등급 × 부위. 칸의 숫자는 거래 조건 세 가지 가운데 가장 싼 가격이다. */
function ScrollGrid({
  rows,
  selected,
  onSelect,
}: {
  rows: PriceRow[]
  selected: PriceRow
  onSelect: (id: number) => void
}) {
  return (
    <div className="px-1 pt-3">
      <h2 className="font-bold">마력 주입 주문서</h2>
      <p className="text-muted-foreground mt-1 text-sm break-keep">등급과 부위를 고르세요. 숫자는 가장 싼 가격이에요.</p>
      <table className="mt-3 w-full table-fixed border-separate border-spacing-y-1.5">
        <thead>
          <tr className="text-sm">
            <th scope="col" className="w-11">
              <span className="sr-only">등급</span>
            </th>
            {SCROLL_PARTS.map((part) => (
              <th key={part} scope="col" className="font-semibold">
                {part}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {scrollGrades(rows).map((grade) => (
            <tr key={grade}>
              <th scope="row" className="text-left text-sm font-semibold">
                {grade}등급
              </th>
              {SCROLL_PARTS.map((part) => {
                const cell = cheapestOf(
                  rows.filter((r) => {
                    const scroll = parseScroll(r.item)
                    return scroll?.grade === grade && scroll.part === part
                  }),
                )
                return (
                  <td key={part} className="p-0 pl-1.5">
                    {cell && (
                      <ScrollCell
                        active={cell.item.displayName === selected.item.displayName}
                        stale={cell.stale}
                        name={`${grade}등급 ${part}`}
                        onClick={() => onSelect(cell.item.id)}
                      >
                        {cell.price === null ? '–' : shortPrice(cell.price.minPrice)}
                      </ScrollCell>
                    )}
                  </td>
                )
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function ScrollCell({
  active,
  stale,
  name,
  onClick,
  children,
}: {
  active: boolean
  /** 지금 가격이 아니면 흐리게 적는다. 언제 가격인지는 고르면 옆에 나온다. */
  stale: boolean
  name: string
  onClick: () => void
  children: ReactNode
}) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        'focus-visible:ring-ring focus-visible:ring-offset-card h-12 w-full rounded-xl text-sm font-medium tracking-tight tabular-nums transition-colors focus-visible:ring-2 focus-visible:ring-offset-2 focus-visible:outline-none',
        active ? 'bg-primary text-primary-foreground font-semibold' : 'bg-muted hover:bg-border',
        !active && stale && 'text-muted-foreground',
      )}
    >
      <span className="sr-only">{name}</span>
      {children}
    </button>
  )
}

/** 칸이 좁아 100만부터는 "900만"으로 줄인다. 정확한 가격은 고르면 옆에 나온다. */
function shortPrice(price: number): string {
  return price < 1_000_000 ? price.toLocaleString('ko-KR') : `${Math.round(price / 10_000).toLocaleString('ko-KR')}만`
}
