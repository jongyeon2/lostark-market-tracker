import { Area, AreaChart, CartesianGrid, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'

import { MARKER_DASH } from '@/features/timeline/eventMarkers'
import { formatKstDay, formatKstShort, toEpochMs } from '@/lib/formatKst'
import { useTimeline } from '@/lib/queries'
import type { PriceSummary } from '@/lib/schemas'

import { trendColor } from './trendColor'

const WEEK_MS = 7 * 24 * 60 * 60 * 1000

/*
  고른 품목의 최근 7일 그래프. 선은 표의 작은 그래프와 같은 값(24시간 간격)으로 그려 마지막 점이 위의 최저가와 정확히
  같다. 기간별 시세 API는 7일치를 1시간 평균으로 줄여서 주므로 선에 쓰지 않고, 같은 응답에 든 이벤트 시각만 쓴다.
  이벤트를 받지 못해도 선은 그대로 보인다.
*/
export function TrendChart({ price }: { price: PriceSummary }) {
  const end = toEpochMs(price.collectedAt)
  const { data } = useTimeline(price.itemId, new Date(end - WEEK_MS).toISOString(), price.collectedAt)

  if (price.trend.length < 2) {
    return <p className="text-muted-foreground py-8 text-center text-sm">아직 그래프를 그릴 만큼 지난 가격이 없어요.</p>
  }

  const points = price.trend.map((p) => ({ t: toEpochMs(p.collectedAt), minPrice: p.minPrice }))
  const start = points[0].t
  const events = (data?.events ?? []).filter((e) => toEpochMs(e.occurredAt) >= start)
  const color = trendColor(price)
  const prices = points.map((p) => p.minPrice)
  const min = Math.min(...prices)
  const max = Math.max(...prices)
  const padding = (max - min || max) * 0.08

  return (
    <div className="space-y-2">
      <div className="h-42.5">
        <ResponsiveContainer width="100%" height="100%">
          <AreaChart data={points} margin={{ top: 8, right: 6, bottom: 0, left: 6 }}>
            <CartesianGrid vertical={false} syncWithTicks stroke="var(--border)" />
            <XAxis
              type="number"
              scale="time"
              dataKey="t"
              domain={['dataMin', 'dataMax']}
              ticks={[start, end]}
              interval={0}
              tickFormatter={formatKstDay}
              tick={<DayTick start={start} />}
              axisLine={false}
              tickLine={false}
            />
            <YAxis
              orientation="right"
              width="auto"
              // 눈금은 실제로 있었던 가장 싼 값과 비싼 값. "4.1만"처럼 줄이면 폭이 좁을 때 눈금이 모두 같아진다.
              domain={[min - padding, max + padding]}
              ticks={min === max ? [min] : [min, max]}
              interval={0}
              tickFormatter={(v: number) => v.toLocaleString('ko-KR')}
              tick={{ fontSize: '0.75rem', fill: 'var(--muted-foreground)' }}
              axisLine={false}
              tickLine={false}
            />
            <Tooltip content={<TrendTooltip />} cursor={{ stroke: 'var(--muted-foreground)' }} />
            {events.map((e) => (
              <ReferenceLine
                key={`${e.occurredAt}-${e.title}`}
                x={toEpochMs(e.occurredAt)}
                stroke="var(--muted-foreground)"
                strokeDasharray={MARKER_DASH}
              />
            ))}
            <Area
              dataKey="minPrice"
              stroke={color}
              strokeWidth={2}
              fill={color}
              fillOpacity={0.12}
              dot={<LastDot lastIndex={points.length - 1} color={color} />}
              activeDot={{ r: 4 }}
              isAnimationActive={false}
            />
          </AreaChart>
        </ResponsiveContainer>
      </div>
      {events.length > 0 && (
        <ul className="text-muted-foreground space-y-1 text-xs">
          {events.map((e) => (
            <li key={`${e.occurredAt}-${e.title}`} className="flex items-center gap-2">
              <span className="border-muted-foreground h-3 shrink-0 border-l border-dashed" aria-hidden="true" />
              <span className="tabular-nums">{formatKstDay(e.occurredAt)}</span>
              <span className="truncate">{e.title}</span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

// 아래 세 컴포넌트의 좌표와 값은 Recharts가 그릴 때 넣어 준다.

/** 첫 날짜는 왼쪽 끝, 마지막 날짜는 오른쪽 끝에 맞춘다. 가운데 정렬이면 글자가 차트 밖으로 잘린다. */
function DayTick({ start, x, y, payload }: { start: number; x?: number; y?: number; payload?: { value: number } }) {
  if (!payload) return null
  return (
    <text x={x} y={y} dy={12} textAnchor={payload.value === start ? 'start' : 'end'} fontSize="0.75rem" fill="var(--muted-foreground)">
      {formatKstDay(payload.value)}
    </text>
  )
}

function LastDot({ lastIndex, color, index, cx, cy }: { lastIndex: number; color: string; index?: number; cx?: number; cy?: number }) {
  return index === lastIndex ? <circle cx={cx} cy={cy} r={4} fill={color} /> : null
}

function TrendTooltip({
  active,
  payload,
}: {
  active?: boolean
  payload?: { payload: { t: number; minPrice: number } }[]
}) {
  const point = payload?.[0]?.payload
  if (!active || !point) return null
  return (
    <div className="bg-popover text-popover-foreground rounded-md border px-3 py-2 text-sm shadow-md">
      <p className="font-semibold tabular-nums">{point.minPrice.toLocaleString('ko-KR')} 골드</p>
      <p className="text-muted-foreground text-xs">{formatKstShort(point.t)}</p>
    </div>
  )
}
