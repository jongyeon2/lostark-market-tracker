import { useRef, useState } from 'react'

import { AsyncBoundary } from '@/components/state/AsyncBoundary'
import { ErrorState } from '@/components/state/ErrorState'
import { Skeleton } from '@/components/ui/skeleton'
import { PillButton } from '@/features/_shared/PillButton'
import { useAvatar, useMarketClasses } from '@/lib/queries'
import { cn } from '@/lib/utils'

import { AvatarCard } from './AvatarCard'
import { ClassPicker } from './ClassPicker'
import { groupClasses, type ClassGroup } from './classes'
import { PAGE_SIZE, Pagination } from './Pagination'
import { PARTS } from './parts'
import { SearchField } from './SearchField'
import { SortSelect, parseSortValue, type SortValue } from './SortSelect'
import { useActiveInView } from './useActiveInView'
import { useAvatarParams } from './useAvatarParams'
import { useDebouncedValue } from './useDebouncedValue'

/*
  아바타: 직업 → 부위 → 목록. 저장해 둔 시세가 아니라 거래소의 지금 매물을 보여 준다.

  직업은 늘 하나가 골라져 있다. 거래소에 올라온 아바타가 부위마다 수천 개라 직업 없이는 찾아볼 수 없다.
*/
export function AvatarPage() {
  const classes = useMarketClasses()
  const groups = groupClasses(classes.data ?? [])
  return (
    <div className="flex flex-col gap-5 md:gap-6">
      <h1 className="text-2xl font-bold md:text-3xl">어떤 직업의 아바타를 찾으세요?</h1>
      <AsyncBoundary
        // 받아 둔 직업 목록이 있으면 다시 받기에 실패해도 그대로 쓴다.
        status={classes.data ? 'success' : classes.status}
        isEmpty={groups.length === 0}
        onRetry={() => classes.refetch()}
        emptyHeading="직업 목록을 불러오지 못했어요"
        emptyBody="잠시 뒤에 다시 들어와 주세요."
        errorMessage="직업 목록을 불러오지 못했어요. 잠시 뒤에 다시 불러와 주세요."
      >
        <AvatarBrowser groups={groups} />
      </AsyncBoundary>
    </div>
  )
}

function AvatarBrowser({ groups }: { groups: readonly ClassGroup[] }) {
  const { characterClass, part, setClass, setPart } = useAvatarParams(groups)
  const [query, setQuery] = useState('')
  const [sortValue, setSortValue] = useState<SortValue>('min_price:asc')
  const q = useDebouncedValue(query.trim())
  const partsRef = useActiveInView(part.code)
  const titleRef = useRef<HTMLHeadingElement>(null)

  /*
    몇 쪽인지를 어느 목록의 쪽인지와 함께 적어 둔다. 직업이나 정렬을 바꾸면 적어 둔 목록과 달라져 저절로 1쪽이 되고,
    바로 되돌아오면 보던 쪽이 다시 열린다. 바뀐 뒤에 1쪽으로 되돌리는 방식은 그 사이에 새 목록의 5쪽 같은 쓸모없는
    요청이 한 번 나간다.
  */
  const listKey = [characterClass, part.code, q, sortValue].join('/')
  const [paging, setPaging] = useState({ listKey, page: 1 })
  const page = paging.listKey === listKey ? paging.page : 1

  const result = useAvatar({ characterClass, part: part.code, q, ...parseSortValue(sortValue), page })
  const items = result.data?.items ?? []
  // 새 목록을 기다리는 동안에는 앞의 목록이 흐리게 남아 있다.
  const waiting = result.isPlaceholderData

  function changePage(next: number) {
    // 기다리는 동안의 쪽 번호는 앞 목록의 것이라, 새 목록에는 없는 쪽일 수 있다.
    if (waiting) return
    setPaging({ listKey, page: next })
    // 휴대폰에서는 쪽 버튼이 긴 목록의 맨 아래에 있다. 새 목록을 처음부터 볼 수 있게 제목으로 올라간다.
    const title = titleRef.current
    if (title && title.getBoundingClientRect().top < 0) title.scrollIntoView({ block: 'start' })
  }

  return (
    <>
      <ClassPicker groups={groups} selected={characterClass} onSelect={setClass} />

      <div
        ref={partsRef}
        role="group"
        aria-label="부위"
        className="relative -mx-5 flex gap-2 overflow-x-auto px-5 py-1 [scrollbar-width:none] md:mx-0 md:flex-wrap md:px-0"
      >
        {PARTS.map((p) => (
          <PillButton key={p.code} active={p === part} onClick={() => setPart(p.code)}>
            {p.label}
          </PillButton>
        ))}
      </div>

      <section className="flex flex-col gap-4 md:gap-5">
        <div className="flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
          <h2 ref={titleRef} aria-live="polite" className="scroll-mt-20 text-xl font-bold">
            {characterClass} {part.label}
          </h2>
          <div className="flex flex-col gap-2 sm:flex-row md:w-130 md:gap-3">
            <SearchField label="이 목록에서 아바타 이름 검색" placeholder="이 목록에서 검색" value={query} onChange={setQuery} />
            <SortSelect value={sortValue} onChange={setSortValue} />
          </div>
        </div>

        <p role="status" className="sr-only">
          {result.data && !waiting && (items.length === 0 ? '찾은 아바타 없음' : `모두 ${result.data.totalCount}개, ${page}쪽`)}
        </p>

        {/* 앞의 목록이 비어 있으면 기다리는 동안 보여 줄 것이 없다. "없어요"라고 먼저 말하지 않는다. */}
        {result.isPending || (waiting && items.length === 0) ? (
          <CardSkeletons />
        ) : result.isError && !result.data ? (
          <ErrorState
            onRetry={() => result.refetch()}
            message="거래소에서 목록을 받지 못했어요. 잠시 뒤에 다시 불러와 주세요."
          />
        ) : items.length === 0 ? (
          <p className="text-muted-foreground py-16 text-center break-keep">
            {q === '' ? '지금 거래소에 올라온 아바타가 없어요.' : `‘${q}’에 맞는 아바타가 없어요. 이름의 일부만 입력해 보세요.`}
          </p>
        ) : (
          <>
            {/* 거래소가 한 번에 10개씩 준다. 넓은 화면에서는 5개씩 두 줄로 딱 맞는다. */}
            <ul
              aria-busy={waiting}
              className={cn('grid gap-3 sm:grid-cols-2 lg:grid-cols-5 lg:gap-4', waiting && 'opacity-50')}
            >
              {/* 같은 아바타가 거래 횟수마다 따로 나와 id가 겹치므로 순서를 함께 쓴다. */}
              {items.map((item, i) => (
                <AvatarCard key={`${item.id}-${i}`} item={item} />
              ))}
            </ul>
            {items.some((item) => item.tradeRemainCount != null) && (
              <p className="text-muted-foreground text-sm break-keep">
                거래 횟수는 산 뒤에 다시 거래할 수 있는 횟수예요. 같은 아바타도 횟수에 따라 따로 팔려요.
              </p>
            )}
          </>
        )}
        {result.data && <Pagination page={page} totalCount={result.data.totalCount} onPageChange={changePage} />}
      </section>
    </>
  )
}

function CardSkeletons() {
  return (
    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5 lg:gap-4" role="status" aria-label="불러오는 중">
      {Array.from({ length: PAGE_SIZE }, (_, i) => (
        <Skeleton key={i} className="h-32 rounded-2xl lg:h-72" />
      ))}
    </div>
  )
}
