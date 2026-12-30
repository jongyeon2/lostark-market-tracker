import { useState } from 'react'

import { shortTradeConditionLabel } from '@/features/_shared/itemLabel'
import { changeRateColorClass } from '@/features/impact/impactFormat'
import type { MarketSearchItem } from '@/lib/schemas'
import { cn } from '@/lib/utils'

import { gradeTextClass } from './grades'

/** 아바타 하나. 넓은 화면에서는 그림 아래에, 휴대폰에서는 그림 옆에 이름과 가격을 놓는다. */
export function AvatarCard({ item }: { item: MarketSearchItem }) {
  const trade = item.tradeRemainCount ?? null
  return (
    <li className="bg-card flex overflow-hidden rounded-2xl border lg:flex-col">
      <Picture iconUrl={item.iconUrl} />
      <div className="flex min-w-0 flex-1 flex-col p-4 xl:p-5">
        <div className="flex min-h-6 items-center justify-between gap-2 text-sm">
          <span className={cn('font-semibold', gradeTextClass(item.grade))}>{item.grade}</span>
          {trade !== null && (
            <span className="bg-muted rounded-md px-2 py-0.5 font-medium whitespace-nowrap">{shortTradeConditionLabel(trade)}</span>
          )}
        </div>
        <h3 className="mt-1 mb-2 font-medium break-keep">{item.name}</h3>
        {/* 이름이 한 줄이든 두 줄이든 옆 카드와 가격의 높이를 맞춘다. */}
        <div className="mt-auto">
          {item.currentMinPrice === null ? (
            <p className="font-semibold">즉시 구매 매물 없음</p>
          ) : (
            <p className="flex items-center gap-1.5 text-xl font-bold tabular-nums">
              <span className="size-4 shrink-0 rounded-full border-2 border-amber-600 bg-amber-400" aria-hidden="true" />
              {item.currentMinPrice.toLocaleString('ko-KR')}
              <span className="sr-only">골드</span>
            </p>
          )}
          <RecentPrice price={item.currentMinPrice} recent={item.recentPrice} />
        </div>
      </div>
    </li>
  )
}

/** 최근 거래가와의 차이. 거래소는 최근 거래가 없으면 0을 보낸다. */
function RecentPrice({ price, recent }: { price: number | null; recent: number | null }) {
  const base = 'text-muted-foreground mt-0.5 text-sm break-keep'
  if (recent === null || recent === 0) return <p className={base}>최근 거래 없음</p>
  if (price === null) return <p className={base}>최근 거래가 {recent.toLocaleString('ko-KR')}</p>
  if (price === recent) return <p className={base}>최근 거래가와 같음</p>

  const rate = price / recent - 1
  const rounded = Math.round(Math.abs(rate) * 100)
  // 공짜가 아닌데 "100% 낮음"이라고 하지 않는다.
  const percent = rate < 0 ? Math.min(rounded, 99) : rounded
  return (
    <p className={base}>
      최근 {recent.toLocaleString('ko-KR')}보다{' '}
      <span className={cn('font-semibold whitespace-nowrap', changeRateColorClass(rate))}>
        {percent === 0 ? '조금' : `${percent.toLocaleString('ko-KR')}%`} {rate > 0 ? '높음' : '낮음'}
      </span>
    </p>
  )
}

function Picture({ iconUrl }: { iconUrl: string }) {
  const [failed, setFailed] = useState(false)
  return (
    <div className="bg-muted flex w-24 shrink-0 items-center justify-center lg:h-32 lg:w-full">
      {!failed && (
        <img src={iconUrl} alt="" loading="lazy" className="size-16 object-contain lg:size-18" onError={() => setFailed(true)} />
      )}
    </div>
  )
}
