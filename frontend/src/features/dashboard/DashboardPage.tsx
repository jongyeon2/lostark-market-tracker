import { useMemo, useRef, useState } from 'react'
import { flushSync } from 'react-dom'

import { AsyncBoundary } from '@/components/state/AsyncBoundary'
import { categoryIdOf, deriveCategories, firstCategoryId } from '@/features/_shared/categories'
import { PillButton } from '@/features/_shared/PillButton'
import { buildPriceRows, byPriceDesc, latestCollectedAt, searchRows } from '@/features/_shared/priceRows'
import { defaultGrade, fitsGrid, SCROLL_CATEGORY_ID, scrollGrades, scrollsOfGrade } from '@/features/_shared/scrollGrid'
import { variantsOf } from '@/features/_shared/variants'
import { formatKstShort } from '@/lib/formatKst'
import { useItems, usePriceSummaries } from '@/lib/queries'
import { useIsWide } from '@/lib/useIsWide'

import { ItemImpactSection } from './ItemImpactSection'
import { NoticeCard, NoticeStrip } from './NoticeCard'
import { OngoingEvents } from './OngoingEvents'
import { PriceSearch } from './PriceSearch'
import { PriceTable } from './PriceTable'
import { ScrollPriceGrid } from './ScrollPriceGrid'
import { SelectedItemCard } from './SelectedItemCard'

/*
  홈: 검색 → 분류 → 시세 표 → 고른 품목 → 진행 중인 이벤트.

  시세는 /api/items/summary 한 번으로 모든 품목을 받는다. 품목마다 따로 부르면 표 하나에 수십 번을 요청하게 된다.
  표에 필요한 값이 이미 다 있으므로 분류를 바꾸거나 검색할 때는 서버를 부르지 않는다.
  소식(공지, 쿠폰, 이벤트)은 따로 불러와서 실패해도 시세 표를 가리지 않는다.
*/
export function DashboardPage() {
  const items = useItems()
  const summaries = usePriceSummaries()
  const wide = useIsWide()

  const [query, setQuery] = useState('')
  const [pickedCategory, setPickedCategory] = useState<string | null>(null)
  const [pickedGrade, setPickedGrade] = useState<number | null>(null)
  const [pickedItemId, setPickedItemId] = useState<number | null>(null)
  // 카드의 버튼으로 바꾼 거래 조건. 바꾸지 않았으면 null이고, 표에서 누른 품목을 그대로 보여 준다.
  const [pickedVariantId, setPickedVariantId] = useState<number | null>(null)
  // 휴대폰에서 고른 줄 아래에 내용을 펼쳤는지. 넓은 화면에서는 옆 카드가 늘 보이므로 쓰지 않는다.
  const [detailOpen, setDetailOpen] = useState(false)
  const [impactOpen, setImpactOpen] = useState(false)
  const impactRef = useRef<HTMLDivElement>(null)
  const impactOpenerRef = useRef<HTMLElement>(null)
  const titleRef = useRef<HTMLHeadingElement>(null)

  // 둘 다 받기 전에는 비워 둔다. 시세를 못 받은 것과 가격이 없는 것을 헷갈리게 보여 주지 않기 위해서다.
  const rows = useMemo(
    () => (items.data && summaries.data ? buildPriceRows(items.data, summaries.data) : []),
    [items.data, summaries.data],
  )
  const categories = useMemo(() => deriveCategories(items.data ?? []), [items.data])

  const searching = query.trim() !== ''
  const categoryId = categories.some((c) => c.id === pickedCategory) ? pickedCategory : firstCategoryId(categories)
  const inCategory = rows.filter((r) => categoryIdOf(r.item) === categoryId)
  const grade = pickedGrade ?? defaultGrade(inCategory)
  const showGrid = !searching && categoryId === SCROLL_CATEGORY_ID && grade !== null && fitsGrid(inCategory)

  const visible = showGrid
    ? scrollsOfGrade(inCategory, grade)
    : [...(searching ? searchRows(rows, query) : inCategory)].sort(byPriceDesc)
  // 고른 것이 없거나 목록에서 사라졌으면 첫 줄을 보여 준다.
  const pickedRow = visible.find((r) => r.item.id === pickedItemId) ?? visible[0] ?? null
  // 거래 조건은 모든 품목에서 찾는다. "거래 불가"로 검색한 목록에는 다른 조건이 없다.
  const variants = pickedRow ? variantsOf(rows, pickedRow) : []
  const selected = variants.find((r) => r.item.id === pickedVariantId) ?? pickedRow

  /*
    표에서 칠할 품목. 휴대폰에서는 줄을 눌러 펼쳤을 때만 칠한다. 펼친 것이 없는데 첫 줄이 칠해져 있으면 이유를 알 수 없다.
    휴대폰의 한 줄 표는 누른 줄 아래에 카드가 붙어 있으므로, 거래 조건을 바꿔도 그 줄에 둔다. 옮기면 누르던 버튼이
    다른 줄 아래로 달아난다.
  */
  const marked = wide || showGrid ? selected : pickedRow
  const markedId = marked && (wide || detailOpen) ? marked.item.id : null

  const title = searching ? `검색 결과 ${visible.length}개` : `${categories.find((c) => c.id === categoryId)?.label ?? ''} 시세`
  const collectedAt = latestCollectedAt(visible)

  /** 보는 목록이 바뀌면 고른 품목과 그 아래 펼친 것을 함께 정리한다. */
  function resetSelection() {
    setPickedItemId(null)
    setPickedVariantId(null)
    setDetailOpen(false)
    setImpactOpen(false)
  }

  function search(next: string) {
    setQuery(next)
    resetSelection()
  }

  function pickCategory(id: string) {
    setPickedCategory(id)
    setPickedGrade(null)
    search('')
  }

  function pickGrade(next: number) {
    setPickedGrade(next)
    resetSelection()
  }

  /*
    휴대폰에서는 누른 줄 아래에 내용을 펼치고, 다시 누르면 접는다. 위쪽에 펼쳐 둔 내용이 접히면 누른 줄이 그만큼
    위로 밀려 화면에서 사라진다. 아이폰은 이를 스스로 바로잡지 않으므로 밀린 만큼 스크롤을 되돌린다.
  */
  function pickItem(id: number, line?: HTMLElement) {
    const before = line?.getBoundingClientRect().top ?? 0
    flushSync(() => {
      setDetailOpen(wide || id !== markedId)
      setPickedItemId(id)
      // 칠한 줄을 다시 눌러 접을 때는 둔다. 비우면 아래에 열어 둔 이벤트 구역이 다른 거래 조건으로 바뀐다.
      if (id !== markedId) setPickedVariantId(null)
    })
    if (line && !wide) window.scrollBy(0, line.getBoundingClientRect().top - before)
  }

  function showImpact(button: HTMLElement) {
    // 구역이 화면에 생긴 뒤에야 그 위치로 옮길 수 있어서 바로 그리게 한다.
    impactOpenerRef.current = button
    flushSync(() => setImpactOpen(true))
    impactRef.current?.focus({ preventScroll: true })
    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    impactRef.current?.scrollIntoView({ behavior: reduceMotion ? 'auto' : 'smooth', block: 'start' })
  }

  /*
    닫으면 키보드 초점을 열었던 버튼으로 돌려준다. 그러지 않으면 페이지 맨 앞부터 다시 찾아와야 한다.
    휴대폰에서 그 줄을 접어 버튼이 사라졌으면 표 제목으로 옮긴다.
  */
  function closeImpact() {
    setImpactOpen(false)
    const opener = impactOpenerRef.current
    if (opener?.isConnected) opener.focus()
    else titleRef.current?.focus()
  }

  const card = selected && (
    <SelectedItemCard row={selected} variants={variants} onVariant={setPickedVariantId} onShowImpact={showImpact} />
  )
  const detail = !wide && detailOpen ? card : null

  return (
    <div className="flex flex-col gap-6 md:gap-8">
      <PriceSearch query={query} onQuery={search} />

      <div
        role="group"
        aria-label="분류"
        className="-mx-5 flex gap-2 overflow-x-auto px-5 py-1 [scrollbar-width:none] md:mx-0 md:flex-wrap md:px-0"
      >
        {categories.map((c) => (
          <PillButton key={c.id} active={!searching && c.id === categoryId} onClick={() => pickCategory(c.id)}>
            {c.label}
            <span className="font-normal tabular-nums max-md:hidden">{c.count}</span>
          </PillButton>
        ))}
      </div>

      <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_22.5rem]">
        <section className="md:bg-card md:overflow-hidden md:rounded-2xl md:border">
          <AsyncBoundary
            // 받아 둔 시세가 있으면 다시 받기에 실패해도(배포 중 등) 그대로 보여 준다. 언제 값인지는 수집 시각으로 알 수 있다.
            status={items.data && summaries.data ? 'success' : items.isError || summaries.isError ? 'error' : 'pending'}
            onRetry={() => {
              if (items.isError) void items.refetch()
              if (summaries.isError) void summaries.refetch()
            }}
            isEmpty={rows.length === 0}
            errorMessage="시세를 불러오지 못했어요. 잠시 뒤에 다시 불러와 주세요."
          >
            <div className="flex items-baseline justify-between gap-3 pb-3 md:px-6 md:pt-6 md:pb-4">
              <h2 ref={titleRef} tabIndex={-1} aria-live="polite" className="scroll-mt-20 text-lg font-bold outline-none md:text-xl">{title}</h2>
              {collectedAt && (
                <p className="text-muted-foreground shrink-0 text-sm">{formatKstShort(collectedAt)} 수집</p>
              )}
            </div>
            {visible.length === 0 ? (
              <p className="text-muted-foreground px-6 py-16 text-center">
                ‘{query.trim()}’에 맞는 품목이 없어요. 이름의 일부만 입력해 보세요.
              </p>
            ) : showGrid ? (
              <ScrollPriceGrid
                rows={visible}
                grades={scrollGrades(inCategory)}
                grade={grade}
                selectedId={markedId}
                detail={detail}
                onGrade={pickGrade}
                onSelect={pickItem}
              />
            ) : (
              // key: 분류나 검색어가 바뀌면 "모두 보기"를 다시 접는다.
              <PriceTable
                key={searching ? `검색:${query}` : categoryId}
                rows={visible}
                inCategory={!searching}
                selectedId={markedId}
                expandable={!wide}
                detail={detail}
                onSelect={pickItem}
                onSelectedHidden={resetSelection}
              />
            )}
          </AsyncBoundary>
        </section>

        {wide ? (
          // 표를 모두 펼쳐 아래쪽 줄을 골라도 카드가 보이도록 따라 내려온다.
          <div className="sticky top-20 space-y-6">
            {card}
            <NoticeCard />
          </div>
        ) : (
          <NoticeStrip />
        )}
      </div>

      {impactOpen && selected && (
        <div ref={impactRef} tabIndex={-1} className="scroll-mt-20 outline-none">
          <ItemImpactSection item={selected.item} onClose={closeImpact} />
        </div>
      )}

      <OngoingEvents />
    </div>
  )
}
