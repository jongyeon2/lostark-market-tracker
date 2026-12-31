import { useState } from 'react'

import { shortTradeConditionLabel } from '@/features/_shared/itemLabel'
import { formatKstShort } from '@/lib/formatKst'
import type { MissingPrice, MissingPrices } from '@/lib/schemas'
import { cn } from '@/lib/utils'

import { StateIcon } from './StateIcon'

/** 오류의 자세한 이유. 서버의 ItemOutcome과 이름이 같다. */
const ERROR_REASONS: Record<string, string> = {
  NOT_FOUND: '거래소에서 못 찾음',
  RATE_LIMITED: '호출 횟수 초과',
  TRANSIENT: '거래소 서버 오류',
  AUTH: 'API 키 오류',
  CLIENT_ERROR: '잘못된 요청',
  TIMEOUT: '시간 초과',
}

/** 처음에 보여 주는 개수. 오류는 놓치면 안 되므로 더 많이 보여 준다. */
const VISIBLE_ERRORS = 10
const VISIBLE_NO_LISTINGS = 3

const COLUMNS = 'lg:grid-cols-[minmax(0,1fr)_15rem_9rem]'

export function isError(item: MissingPrice): boolean {
  return item.reason !== 'NO_LISTING'
}

/** 시세가 안 들어오는 품목. 매물 없음은 고장이 아니므로 회색으로, 오류만 빨간색으로 보여 준다. */
export function MissingPricesCard({ missing }: { missing: MissingPrices }) {
  const [showAll, setShowAll] = useState(false)
  const { items, collectedAt } = missing
  const errors = items.filter(isError).length
  const visible = errors > VISIBLE_ERRORS ? VISIBLE_ERRORS : errors + VISIBLE_NO_LISTINGS
  const shown = showAll ? items : items.slice(0, visible)
  const hidden = items.length - shown.length

  return (
    <section className="overflow-hidden rounded-2xl border">
      <div className="flex flex-wrap items-baseline justify-between gap-x-4 px-5 pt-5 pb-3 md:px-6 md:pt-6">
        <h2 className="text-lg font-bold">
          시세가 안 들어오는 품목 <span className="text-muted-foreground font-normal">{items.length}개</span>
        </h2>
        {collectedAt !== null && (
          <span className="text-muted-foreground text-sm">{formatKstShort(collectedAt)} 수집 기준</span>
        )}
      </div>
      {items.length === 0 ? (
        <p className="text-muted-foreground px-5 pb-6 md:px-6">
          {collectedAt === null ? '아직 수집 기록이 없어요.' : '모든 품목의 시세가 들어오고 있어요.'}
        </p>
      ) : (
        <>
          <div className={cn('text-muted-foreground hidden gap-4 px-6 pb-2 text-sm lg:grid', COLUMNS)}>
            <span>품목</span>
            <span>이유</span>
            <span>마지막 시세</span>
          </div>
          <ul>
            {shown.map((item) => (
              <li
                key={item.itemId}
                className={cn(
                  'grid grid-cols-[1fr_auto] items-center gap-x-4 gap-y-1 border-t px-5 py-3.5 md:px-6',
                  COLUMNS,
                  isError(item) && 'bg-destructive/6',
                )}
              >
                <span className="col-span-2 font-medium lg:col-span-1">
                  {item.name}
                  {item.tradeRemainCount !== null && ` (${shortTradeConditionLabel(item.tradeRemainCount)})`}
                </span>
                <Reason item={item} />
                <span className="text-muted-foreground whitespace-nowrap tabular-nums">
                  {item.lastPricedAt === null ? '아직 없음' : formatKstShort(item.lastPricedAt)}
                </span>
              </li>
            ))}
          </ul>
        </>
      )}
      {hidden > 0 && (
        <button
          type="button"
          onClick={() => setShowAll(true)}
          className="hover:bg-accent focus-visible:ring-ring h-12 w-full border-t focus-visible:ring-2 focus-visible:outline-none focus-visible:ring-inset"
        >
          {hidden}개 더 보기
        </button>
      )}
    </section>
  )
}

function Reason({ item }: { item: MissingPrice }) {
  if (!isError(item)) {
    return (
      <span className="text-muted-foreground flex items-center gap-2">
        <StateIcon state="none" />
        매물 없음
      </span>
    )
  }
  const detail = ERROR_REASONS[item.reason]
  return (
    <span className="flex items-center gap-2">
      <StateIcon state="error" />
      <span className="text-destructive font-semibold whitespace-nowrap">오류</span>
      {detail !== undefined && <span className="text-sm">{detail}</span>}
    </span>
  )
}
