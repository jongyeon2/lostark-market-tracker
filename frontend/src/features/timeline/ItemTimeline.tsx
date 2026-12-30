import { useMemo } from 'react'

import { ErrorState } from '@/components/state/ErrorState'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { ChangeRate } from '@/features/_shared/ChangeRate'
import { ItemIcon } from '@/features/_shared/ItemIcon'
import { itemLabel } from '@/features/_shared/itemLabel'
import type { PriceRow } from '@/features/_shared/priceRows'
import { parseScroll } from '@/features/_shared/scrollGrid'
import { koreanDate } from '@/lib/dateText'
import { addDays, formatKstShort, kstDateOf, kstMidnight } from '@/lib/formatKst'
import { useTimeline } from '@/lib/queries'

import { BigMovesCard } from './BigMovesCard'
import { buildDailyPrices, compareEvents, findBigMoves, formatGold, type DailyPrice } from './dailyPrices'
import { EventChangesCard } from './EventChangesCard'
import { PriceTimelineChart } from './PriceTimelineChart'
import { RangeControls } from './RangeControls'
import type { TimelineRange } from './useTimelineParams'
import { VariantButtons } from './VariantButtons'

/** 고른 품목의 가격, 그래프, 크게 움직인 날, 이벤트 전후 변화. */
export function ItemTimeline({
  row,
  variants,
  priceFailed,
  range,
  today,
  onSelect,
  onDays,
  onDates,
}: {
  row: PriceRow
  /** 거래 조건만 다른 같은 이름의 품목들. 거래 조건이 없는 품목은 자기 하나. */
  variants: PriceRow[]
  /** 지금 가격을 불러오지 못했으면 true. 가격이 없는 품목과 구분한다. */
  priceFailed: boolean
  range: TimelineRange
  today: string
  onSelect: (id: number) => void
  onDays: (days: number) => void
  onDates: (from: string, to: string) => void
}) {
  const { item, price, stale } = row
  /*
    보여 줄 기간보다 앞으로 하루, 뒤로 7일을 더 받는다. 첫날도 전날과 비교하고, 기간이 끝날 무렵의 이벤트도 7일 뒤를
    비교하기 위해서다. 하루 단위로 맞춰 두면 하루 동안 요청이 같아서, 화면을 오가도 받아 둔 것을 다시 쓴다.
  */
  const timeline = useTimeline(
    item.id,
    new Date(kstMidnight(addDays(range.from, -1))).toISOString(),
    new Date(kstMidnight(addDays(range.to, 8)) - 1000).toISOString(),
  )
  const prices = useMemo(
    () => (timeline.data ? buildDailyPrices(timeline.data, price, today) : []),
    [timeline.data, price, today],
  )
  const shown = prices.filter((p) => p.day >= range.from && p.day <= range.to)
  const events = (timeline.data?.events ?? []).filter((e) => {
    const day = kstDateOf(e.occurredAt)
    return shown.length > 0 && day >= shown[0].day && day <= shown[shown.length - 1].day
  })
  const endsWithCurrent = range.to === today && price !== null && kstDateOf(price.collectedAt) === today
  const scroll = parseScroll(item)

  return (
    <div className="min-w-0 space-y-6">
      <section className="bg-card space-y-5 rounded-2xl border p-5 lg:p-6" aria-label="시세 그래프">
        <div className="flex flex-col gap-4 xl:flex-row xl:items-start xl:justify-between">
          <div className="flex min-w-0 items-center gap-4">
            {scroll ? (
              <span className="bg-selected text-primary flex size-14 shrink-0 items-center justify-center rounded-xl text-sm font-bold">
                {scroll.grade}등급
              </span>
            ) : (
              <ItemIcon key={item.id} iconUrl={item.iconUrl} roleGroup={item.roleGroup} size="lg" />
            )}
            <div className="min-w-0">
              <h2 className="font-medium break-keep">{itemLabel({ ...item, tradeRemainCount: null })}</h2>
              {price === null ? (
                <p className="text-muted-foreground mt-1 text-sm break-keep">
                  {priceFailed ? '지금 가격을 불러오지 못했어요.' : '아직 거래소에서 확인된 가격이 없어요.'}
                </p>
              ) : (
                <p className="flex flex-wrap items-baseline gap-x-3">
                  <span>
                    <span className="text-3xl font-bold tabular-nums md:text-4xl">{price.minPrice.toLocaleString('ko-KR')}</span>
                    <span className="ml-1">골드</span>
                  </span>
                  {!stale && <ChangeSinceStart shown={shown} range={range} today={today} now={price.minPrice} />}
                </p>
              )}
            </div>
          </div>
          <RangeControls range={range} today={today} onDays={onDays} onDates={onDates} />
        </div>

        {variants.length > 1 && (
          <VariantButtons variants={variants} selectedId={item.id} priceFailed={priceFailed} onSelect={onSelect} />
        )}

        <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-2 text-sm">
          <p className="text-muted-foreground flex flex-wrap gap-x-5 gap-y-1">
            <HighLow shown={shown} />
            {price !== null &&
              (stale ? (
                <span className="break-keep">
                  {formatKstShort(price.collectedAt)} 가격이에요. 그 뒤로는 확인된 가격이 없어요.
                </span>
              ) : (
                <span>{formatKstShort(price.collectedAt)} 수집</span>
              ))}
          </p>
          <Legend />
        </div>

        {/* 받아 둔 시세가 있으면 다시 받다가 실패해도 그대로 보여 준다. */}
        {timeline.isPending ? (
          <div role="status" aria-label="그래프를 불러오는 중">
            <Skeleton className="h-72 w-full md:h-90" />
          </div>
        ) : !timeline.data ? (
          <ErrorState onRetry={() => timeline.refetch()} />
        ) : shown.length === 0 ? (
          <div className="flex h-72 flex-col items-center justify-center gap-4 text-center md:h-90">
            <p className="text-muted-foreground">이 기간에는 시세가 없어요.</p>
            {range.days !== 30 && <Button onClick={() => onDays(30)}>최근 30일 보기</Button>}
          </div>
        ) : (
          <>
            <PriceTimelineChart prices={shown} events={events} />
            <p className="text-muted-foreground text-sm break-keep">
              하루 평균 가격이에요.{endsWithCurrent && ' 오늘의 최저가는 평균 대신 마지막으로 모은 가격이에요.'}
            </p>
          </>
        )}
      </section>

      {shown.length > 0 && (
        <div className="grid items-start gap-6 xl:grid-cols-2">
          <BigMovesCard moves={findBigMoves(prices, range, today)} />
          <EventChangesCard changes={compareEvents(timeline.data?.events ?? [], prices, range, today)} />
        </div>
      )}
    </div>
  )
}

/** "30일 전보다 ▲102%". 기간 중간에 나온 품목은 "12월 28일보다"처럼 첫 시세의 날짜와 비교한다. */
function ChangeSinceStart({
  shown,
  range,
  today,
  now,
}: {
  shown: DailyPrice[]
  range: TimelineRange
  today: string
  now: number
}) {
  const start = shown.find((p) => p.min !== null)
  if (!start?.min || start.day === today) return null
  return (
    <span className="inline-flex items-baseline gap-1.5 text-sm md:text-base">
      <span className="text-muted-foreground">
        {range.days !== null && start.day === range.from ? `${range.days}일 전` : koreanDate(start.day)}보다
      </span>
      <ChangeRate rate={now / start.min - 1} className="font-semibold" />
    </span>
  )
}

/** 그래프에 보이는 최저가 가운데 가장 비싼 값과 싼 값. */
function HighLow({ shown }: { shown: DailyPrice[] }) {
  const values = shown.flatMap((p) => p.min ?? [])
  if (values.length < 2) return null
  return (
    <>
      <span>
        최고 <strong className="text-foreground font-semibold tabular-nums">{formatGold(Math.max(...values))}</strong>
      </span>
      <span>
        최저 <strong className="text-foreground font-semibold tabular-nums">{formatGold(Math.min(...values))}</strong>
      </span>
    </>
  )
}

function Legend() {
  return (
    <ul className="text-muted-foreground flex gap-4" aria-label="선 구분">
      <li className="flex items-center gap-2">
        <span className="bg-chart-min h-0.75 w-5 rounded-full" aria-hidden="true" />
        최저가
      </li>
      <li className="flex items-center gap-2">
        <span className="border-chart-avg w-5 border-t-2 border-dashed" aria-hidden="true" />
        평균 거래가
      </li>
    </ul>
  )
}
