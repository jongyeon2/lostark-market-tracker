import { useMemo, useRef, useState } from 'react'
import { flushSync } from 'react-dom'
import { ChevronDown } from 'lucide-react'

import { EmptyState } from '@/components/state/EmptyState'
import { ErrorState } from '@/components/state/ErrorState'
import { Skeleton } from '@/components/ui/skeleton'
import { categoryIdOf, deriveCategories, firstCategoryId } from '@/features/_shared/categories'
import { buildPriceRows } from '@/features/_shared/priceRows'
import { groupByName, variantsOf } from '@/features/_shared/variants'
import { useItems, usePriceSummaries } from '@/lib/queries'
import { useIsWide } from '@/lib/useIsWide'
import { cn } from '@/lib/utils'

import { ItemPicker } from './ItemPicker'
import { ItemTimeline } from './ItemTimeline'
import { useTimelineParams } from './useTimelineParams'

/*
  품목 타임라인: 왼쪽에서 품목을 고르고 오른쪽에서 기간별 시세를 본다. 휴대폰에서는 품목 고르기를 접어 두었다가 누르면 편다.

  고른 품목과 기간은 주소에 있다(useTimelineParams). 지금 가격은 홈과 같은 요약(/api/items/summary)을 쓰고, 이를 받지
  못해도 그래프는 보여 준다.
*/
export function TimelinePage() {
  const items = useItems()
  const summaries = usePriceSummaries()
  const wide = useIsWide()
  const { itemId, range, today, setItem, setDays, setDates } = useTimelineParams()
  const [pickerOpen, setPickerOpen] = useState(false)
  const pickerButtonRef = useRef<HTMLButtonElement>(null)

  const rows = useMemo(
    () => (items.data && !summaries.isPending ? buildPriceRows(items.data, summaries.data ?? []) : []),
    [items.data, summaries.data, summaries.isPending],
  )

  if (items.isPending || summaries.isPending) return <PageSkeleton />
  if (!items.data) return <ErrorState onRetry={() => items.refetch()} />
  if (rows.length === 0) return <EmptyState />

  // 주소에 품목이 없거나 지금은 모으지 않는 품목이면 첫 분류의 첫 품목을 보여 준다.
  const categories = deriveCategories(rows.map((r) => r.item))
  const firstCategory = firstCategoryId(categories)
  const requested = rows.find((r) => r.item.id === itemId)
  const selected = requested ?? groupByName(rows.filter((r) => categoryIdOf(r.item) === firstCategory))[0] ?? rows[0]

  const categoryLabel = categories.find((c) => c.id === categoryIdOf(selected.item))?.label ?? '품목'

  function select(id: number) {
    if (wide || !pickerOpen) {
      setItem(id)
      return
    }
    // 휴대폰에서는 고르면 목록을 접는다. 누른 줄이 사라지므로 키보드 초점을 여는 버튼으로 옮긴다.
    flushSync(() => {
      setItem(id)
      setPickerOpen(false)
    })
    pickerButtonRef.current?.focus()
  }

  return (
    <>
      <h1 className="sr-only">품목 타임라인</h1>
      {itemId !== null && !requested && (
        <p className="bg-muted mb-4 rounded-xl px-4 py-3 text-sm break-keep" role="status">
          지금은 모으지 않는 품목이라 다른 품목을 보여 드려요.
        </p>
      )}
      <div className="grid grid-cols-1 items-start gap-4 lg:grid-cols-[17.5rem_minmax(0,1fr)] lg:gap-6">
        <div className="bg-card rounded-2xl border p-3 lg:sticky lg:top-20 lg:max-h-[calc(100dvh-6rem)] lg:overflow-y-auto">
          {!wide && (
            <button
              ref={pickerButtonRef}
              type="button"
              aria-expanded={pickerOpen}
              onClick={() => setPickerOpen(!pickerOpen)}
              className="focus-visible:ring-ring flex min-h-11 w-full items-center gap-2 rounded-xl px-2 text-left focus-visible:ring-2 focus-visible:outline-none"
            >
              <span className="min-w-0 flex-1 truncate font-semibold">{categoryLabel}</span>
              <span className="text-primary shrink-0 text-sm font-semibold">{pickerOpen ? '닫기' : '품목 바꾸기'}</span>
              <ChevronDown className={cn('text-primary size-4 shrink-0', pickerOpen && 'rotate-180')} aria-hidden="true" />
            </button>
          )}
          {(wide || pickerOpen) && (
            <div className={cn(!wide && 'mt-3')}>
              <ItemPicker rows={rows} selected={selected} onSelect={select} onCategory={setItem} />
            </div>
          )}
        </div>
        <ItemTimeline
          row={selected}
          variants={variantsOf(rows, selected)}
          priceFailed={summaries.isError && !summaries.data}
          range={range}
          today={today}
          onSelect={setItem}
          onDays={setDays}
          onDates={setDates}
        />
      </div>
    </>
  )
}

function PageSkeleton() {
  return (
    <div className="grid grid-cols-1 gap-4 lg:grid-cols-[17.5rem_minmax(0,1fr)] lg:gap-6" role="status" aria-label="불러오는 중">
      <Skeleton className="h-17 rounded-2xl lg:h-160" />
      <Skeleton className="h-140 rounded-2xl" />
    </div>
  )
}
