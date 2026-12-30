import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'

import { EmptyState } from '@/components/state/EmptyState'
import { ErrorState } from '@/components/state/ErrorState'
import { Skeleton } from '@/components/ui/skeleton'
import { useAdventure } from '@/lib/queries'
import type { MarketSearchItem } from '@/lib/schemas'
import { cn } from '@/lib/utils'

import { ContinentPicker } from './ContinentPicker'
import { SearchField } from './SearchField'
import { SortSelect, parseSortValue, type SortValue } from './SortSelect'
import { TomeRow } from './TomeRow'
import { ALL_LABEL, groupByContinent } from './tomes'
import { useCollected } from './useCollected'

/*
  모험의 서: 대륙마다 수집품을 채우는 책이다. 대륙을 고르면 수집품의 1개 가격을 보여 주고, 다 모은 것은 체크해 둔다.

  서버가 수집품 140종을 한 번에 준다. 대륙을 바꾸거나 검색하고 정렬하는 일은 모두 화면에서 하므로 요청을 더 보내지
  않는다. 수집품마다 필요한 개수가 다르고 거래소는 그 개수를 알려 주지 않으므로 드는 비용의 합계는 적지 않는다.
*/
export function AdventurePage() {
  const { data, status, refetch } = useAdventure()
  return (
    <div className="flex flex-col gap-5 md:gap-6">
      {data ? (
        <Tomes items={data.items} />
      ) : (
        <>
          <Title />
          {status === 'error' ? (
            <ErrorState onRetry={() => refetch()} message="거래소에서 수집품을 받지 못했어요. 잠시 뒤에 다시 불러와 주세요." />
          ) : (
            <ListSkeleton />
          )}
        </>
      )}
    </div>
  )
}

function Title({ saveFailed = false }: { saveFailed?: boolean }) {
  return (
    <div>
      <h1 className="text-2xl font-bold md:text-3xl">모험의 서 수집품</h1>
      <p className="text-muted-foreground mt-1 break-keep">
        가격은 1개 기준이에요.{' '}
        {saveFailed
          ? '이 브라우저는 저장이 막혀 있어, 체크한 것이 다른 화면으로 가면 사라져요.'
          : '다 모은 수집품을 체크해 두면 이 브라우저에 저장돼요.'}
      </p>
    </div>
  )
}

function Tomes({ items }: { items: MarketSearchItem[] }) {
  const [params, setParams] = useSearchParams()
  const { collected, mark, saveFailed } = useCollected()
  const [query, setQuery] = useState('')
  const [sortValue, setSortValue] = useState<SortValue>('min_price:asc')

  const all = { name: ALL_LABEL, items }
  const groups = [all, ...groupByContinent(items)]
  // 고른 대륙은 주소에 둔다(/adventure?continent=유디아). 없거나 모르는 이름이면 전체를 보여 준다.
  const selected = groups.find((g) => g.name === params.get('continent')) ?? all

  /*
    "안 모은 것만"을 켠 순간에 이미 모은 것을 적어 두고 그것만 숨긴다. 지금 모은 것을 모두 숨기면 체크하자마자 줄이
    사라져, 잘못 눌렀을 때 되돌릴 수 없고 다음에 누를 줄도 위로 밀린다. 대륙을 옮기면 다시 적는다.
  */
  const [hidden, setHidden] = useState<ReadonlySet<number> | null>(null)
  const [seen, setSeen] = useState(selected.name)
  if (selected.name !== seen) {
    setSeen(selected.name)
    if (hidden) setHidden(collected)
  }

  const isDone = (item: MarketSearchItem) => collected.has(item.id)
  const progress = groups.map((g) => ({ name: g.name, done: g.items.filter(isDone).length, total: g.items.length }))
  const done = selected.items.filter(isDone).length
  const total = selected.items.length
  const q = query.trim()
  const found = selected.items.filter((item) => item.name.includes(q))
  const visible = found.filter((item) => !(hidden?.has(item.id) && isDone(item))).sort(byPrice(sortValue))

  /** 보여 줄 줄이 없는 까닭. 모아서 숨긴 것과 다른 대륙에 있는 것을 "없다"고 하지 않는다. */
  function emptyText() {
    if (q === '') return `${selected.name} 수집품을 모두 모았어요.`
    if (found.length > 0) return `‘${q}’에 맞는 수집품은 이미 모았어요.`
    if (items.some((item) => item.name.includes(q))) return `‘${q}’에 맞는 수집품은 다른 대륙에 있어요. 전체에서 찾아보세요.`
    return `‘${q}’에 맞는 수집품이 없어요. 이름의 일부만 입력해 보세요.`
  }

  function setDone(ids: number[], next: boolean) {
    mark(ids, next)
    // 체크를 풀면 숨길 것에서도 뺀다. 남겨 두면 다시 체크하는 순간 사라진다.
    if (!next && hidden) setHidden(new Set([...hidden].filter((id) => !ids.includes(id))))
  }

  function select(name: string) {
    if (name === selected.name) return
    setParams(name === ALL_LABEL ? {} : { continent: name })
  }

  if (items.length === 0) return <EmptyState />

  return (
    <>
      <div className="flex flex-col gap-4 md:flex-row md:items-end md:justify-between">
        <Title saveFailed={saveFailed} />
        <div className="md:w-80 lg:w-105">
          <p className="flex items-baseline justify-between gap-3" aria-live="polite" aria-atomic="true">
            <span className="font-semibold">{selected.name}</span>
            <span className="tabular-nums">
              <span className="text-primary text-xl font-bold">{done}</span> / {total}종 모음
            </span>
          </p>
          <div className="bg-muted mt-2 h-2.5 overflow-hidden rounded-full" aria-hidden="true">
            <div className="bg-primary h-full rounded-full" style={{ width: `${(done / total) * 100}%` }} />
          </div>
        </div>
      </div>

      <div className="grid grid-cols-1 items-start gap-4 lg:grid-cols-[17.5rem_minmax(0,1fr)] lg:gap-6">
        <ContinentPicker continents={progress} selected={selected.name} onSelect={select} />

        <section className="flex min-w-0 flex-col gap-4" aria-label={`${selected.name} 수집품`}>
          <div className="flex flex-wrap gap-2 md:gap-3">
            <div className="flex w-full sm:w-auto sm:flex-1">
              <SearchField
                label="수집품 이름 검색"
                placeholder={selected === all ? '수집품 이름 검색' : `${selected.name} 안에서 검색`}
                value={query}
                onChange={setQuery}
              />
            </div>
            {selected !== all && (
              <ToolButton active={done === total} onClick={() => setDone(selected.items.map((i) => i.id), done < total)}>
                모두 모음
              </ToolButton>
            )}
            <ToolButton active={hidden !== null} onClick={() => setHidden(hidden ? null : collected)}>
              안 모은 것만
            </ToolButton>
            <SortSelect value={sortValue} onChange={setSortValue} />
          </div>

          <p role="status" className="sr-only">
            {visible.length === 0 ? emptyText() : `${visible.length}종 표시`}
          </p>
          {visible.length === 0 ? (
            <p className="text-muted-foreground py-16 text-center break-keep">{emptyText()}</p>
          ) : (
            <ul className="grid gap-3 xl:grid-cols-2">
              {visible.map((item) => (
                <TomeRow key={item.id} item={item} collected={isDone(item)} onChange={(next) => setDone([item.id], next)} />
              ))}
            </ul>
          )}
        </section>
      </div>
    </>
  )
}

function ToolButton({ active, onClick, children }: { active: boolean; onClick: () => void; children: string }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        'focus-visible:ring-ring focus-visible:ring-offset-background h-12 shrink-0 rounded-xl px-4 max-sm:grow font-semibold whitespace-nowrap transition-colors focus-visible:ring-2 focus-visible:ring-offset-2 focus-visible:outline-none',
        active ? 'bg-primary text-primary-foreground' : 'bg-muted hover:bg-border',
      )}
    >
      {children}
    </button>
  )
}

/** 가격순. 가격이 없는 것(null, 최근 거래가 0)은 어느 방향이든 맨 뒤에 둔다. 0골드로 보면 가장 싼 물건이 된다. */
function byPrice(sortValue: SortValue) {
  const { sort, dir } = parseSortValue(sortValue)
  const priceOf = (item: MarketSearchItem) => (sort === 'min_price' ? item.currentMinPrice : item.recentPrice) || null
  return (a: MarketSearchItem, b: MarketSearchItem) => {
    const x = priceOf(a)
    const y = priceOf(b)
    if (x === null || y === null) return Number(x === null) - Number(y === null)
    return dir === 'asc' ? x - y : y - x
  }
}

function ListSkeleton() {
  return (
    <div className="grid grid-cols-1 gap-4 lg:grid-cols-[17.5rem_minmax(0,1fr)] lg:gap-6" role="status" aria-label="불러오는 중">
      <Skeleton className="h-12 rounded-2xl lg:h-160" />
      <div className="grid content-start gap-3 xl:grid-cols-2">
        {Array.from({ length: 14 }, (_, i) => (
          <Skeleton key={i} className="h-19 rounded-2xl" />
        ))}
      </div>
    </div>
  )
}
