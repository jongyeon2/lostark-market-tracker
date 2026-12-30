import {
  Area,
  CartesianGrid,
  ComposedChart,
  Line,
  ResponsiveContainer,
  Tooltip,
  usePlotArea,
  useXAxisScale,
  XAxis,
  YAxis,
} from 'recharts'

import { EVENT_MARKERS, MARKER_DASH } from '@/features/_shared/eventMarkers'
import { koreanDate } from '@/lib/dateText'
import { addDays, daysBetween, formatKstDay, kstDateOf, kstMidnight } from '@/lib/formatKst'
import type { EventPoint } from '@/lib/schemas'

import { formatGold, type DailyPrice } from './dailyPrices'

const MIN_COLOR = 'var(--chart-min)'
const AVG_COLOR = 'var(--chart-avg)'

// 눈금은 "1.5만"처럼 줄여 적는다. 소수 두 자리까지 두어야 "1.25만"이 "1.3만"으로 바뀌지 않는다.
const compactGold = new Intl.NumberFormat('ko-KR', {
  notation: 'compact',
  maximumFractionDigits: 2,
  // 줄여 적을 때는 "1500만"처럼 쉼표를 빼는 것이 기본이라, 화면의 다른 가격과 같게 쉼표를 켠다.
  useGrouping: true,
})

interface ChartRow extends DailyPrice {
  /** 그 날짜의 한국 자정(epoch ms). 가로축의 위치. */
  t: number
  /** 이웃한 값이 없어 선이 그려지지 않는 날. 점으로 대신 보여 준다. */
  minAlone: boolean
  avgAlone: boolean
}

/*
  혼자 남은 날에만 점을 찍는다. 기간을 바꾸는 순간 차트가 이전 기간의 점을 이 함수로 한 번 더 그리므로, 바깥의 시세
  목록을 순서(index)로 찾지 않고 점이 가진 값(payload)만 본다.
*/
function loneDot(alone: 'minAlone' | 'avgAlone', color: string) {
  return function LoneDot({ cx, cy, index, payload }: { cx?: number; cy?: number; index?: number; payload?: ChartRow }) {
    if (!payload?.[alone]) return <g key={index} />
    return <circle key={index} cx={cx} cy={cy} r={4} fill={color} />
  }
}
const minDot = loneDot('minAlone', MIN_COLOR)
const avgDot = loneDot('avgAlone', AVG_COLOR)

/*
  하루에 점 하나인 시세 그래프. 최저가(면이 있는 실선)와 평균 거래가(점선)는 재는 방법이 달라 이어 그리지 않는다.
  이벤트는 그 날짜에 세로 점선으로 표시한다. 이벤트 때문에 가격이 바뀌었다고 말하지는 않는다.
*/
export function PriceTimelineChart({
  prices,
  events,
}: {
  prices: DailyPrice[]
  events: EventPoint[]
}) {
  const avgDays = prices.filter((p) => p.avg !== null).length
  const rows: ChartRow[] = prices.map((p, i) => ({
    ...p,
    t: kstMidnight(p.day),
    minAlone: p.min !== null && prices[i - 1]?.min == null && prices[i + 1]?.min == null,
    // 평균 거래가는 빈 날을 건너 이어 그리므로, 값이 하나뿐일 때만 혼자 남는다.
    avgAlone: p.avg !== null && avgDays === 1,
  }))
  const first = prices[0].day
  const last = prices[prices.length - 1].day
  const goldTicks = priceTicks(Math.max(...prices.flatMap((p) => [p.min ?? 0, p.avg ?? 0])))

  return (
    <div className="h-72 md:h-90">
      <ResponsiveContainer width="100%" height="100%">
        <ComposedChart aria-label={`${koreanDate(first)}부터 ${koreanDate(last)}까지의 시세 그래프`} data={rows} margin={{ top: 32, right: 20, bottom: 0, left: 0 }}>
          <CartesianGrid vertical={false} stroke="var(--border)" />
          <XAxis
            type="number"
            scale="time"
            dataKey="t"
            domain={first === last ? ['dataMin - 1', 'dataMax + 1'] : ['dataMin', 'dataMax']}
            ticks={dayTicks(first, last)}
            interval="equidistantPreserveStart"
            minTickGap={12}
            tickFormatter={formatKstDay}
            tick={{ fontSize: '0.8rem', fill: 'var(--muted-foreground)' }}
            tickMargin={8}
            height={36}
            axisLine={{ stroke: 'var(--border)' }}
            tickLine={false}
          />
          <YAxis
            width="auto"
            domain={[0, goldTicks[goldTicks.length - 1]]}
            ticks={goldTicks}
            tickFormatter={(v: number) => compactGold.format(v)}
            tick={{ fontSize: '0.8rem', fill: 'var(--muted-foreground)' }}
            axisLine={false}
            tickLine={false}
          />
          <EventLines events={events} />
          <Area
            dataKey="min"
            stroke={MIN_COLOR}
            strokeWidth={2.5}
            fill={MIN_COLOR}
            fillOpacity={0.1}
            dot={minDot}
            activeDot={{ r: 6, fill: MIN_COLOR, stroke: 'var(--card)', strokeWidth: 2 }}
            isAnimationActive={false}
          />
          <Line
            dataKey="avg"
            stroke={AVG_COLOR}
            strokeWidth={2}
            strokeDasharray="5 4"
            dot={avgDot}
            activeDot={{ r: 4, fill: AVG_COLOR, stroke: 'var(--card)', strokeWidth: 2 }}
            connectNulls
            isAnimationActive={false}
          />
          <Tooltip
            content={<DayTooltip events={events} />}
            cursor={{ stroke: 'var(--foreground)' }}
            isAnimationActive={false}
          />
        </ComposedChart>
      </ResponsiveContainer>
    </div>
  )
}

/** 0부터 가장 비싼 값까지 5칸 안팎. 간격은 5천, 1만, 2만처럼 읽기 쉬운 수로 맞춘다. */
function priceTicks(max: number): number[] {
  const rough = max / 5
  const unit = 10 ** Math.floor(Math.log10(rough))
  const step = ([1, 2, 5].find((n) => n * unit >= rough) ?? 10) * unit
  return Array.from({ length: Math.ceil(max / step) + 1 }, (_, i) => i * step)
}

/** 첫날부터 같은 간격으로 8개 안팎. 자리가 모자라면 차트가 스스로 솎아 낸다. */
function dayTicks(first: string, last: string): number[] {
  const days = daysBetween(first, last)
  const step = [1, 2, 5, 10, 15, 30].find((n) => days / n <= 7) ?? Math.ceil(days / 7)
  const ticks: number[] = []
  for (let day = first; day <= last; day = addDays(day, step)) ticks.push(kstMidnight(day))
  return ticks
}

/*
  이벤트 표시. 90일이면 매주 있는 패치의 이름이 서로 겹치므로 자리가 있는 것만 이름을 적는다. 드문 이벤트를 먼저,
  같은 종류면 최근 것을 먼저 놓는다. 이름이 빠진 이벤트도 선은 남고, 가리키면 이름이 나온다.
*/
function EventLines({ events }: { events: EventPoint[] }) {
  const plot = usePlotArea()
  const scale = useXAxisScale()
  if (!plot || !scale) return null

  const rem = parseFloat(getComputedStyle(document.documentElement).fontSize)
  const right = plot.x + plot.width
  const placed: { left: number; width: number }[] = []
  const marks = [...events]
    .sort(
      (a, b) =>
        Number(a.eventType === 'GENERAL_PATCH') - Number(b.eventType === 'GENERAL_PATCH') ||
        b.occurredAt.localeCompare(a.occurredAt),
    )
    .map((event) => {
      const x = Number(scale(kstMidnight(kstDateOf(event.occurredAt))))
      // 처음 그려지거나 기간이 바뀌는 순간에는 가로축이 아직 맞지 않아, 위치가 없거나 그래프 밖으로 나온다.
      if (!(x >= plot.x - 1 && x <= right + 1)) return null
      const text = EVENT_MARKERS[event.eventType].koLabel
      const width = (text.length * 0.75 + 1.1) * rem
      const left = Math.min(Math.max(x - width / 2, 0), right + 16 - width)
      const fits = placed.every((p) => left >= p.left + p.width + 4 || left + width + 4 <= p.left)
      if (fits) placed.push({ left, width })
      return { event, x, text, width, left, fits }
    })
    .filter((mark) => mark !== null)

  return (
    <g>
      {marks.map(({ event, x, text, width, left, fits }) => (
        <g key={`${event.occurredAt}-${event.title}`}>
          <line
            x1={x}
            x2={x}
            y1={plot.y}
            y2={plot.y + plot.height}
            stroke="var(--muted-foreground)"
            strokeWidth={1.5}
            strokeDasharray={MARKER_DASH}
          />
          {fits && (
            <>
              <rect x={left} y={plot.y - 1.6 * rem} width={width} height={1.5 * rem} rx={0.75 * rem} fill="var(--muted)" />
              <text
                x={left + width / 2}
                y={plot.y - 0.85 * rem}
                textAnchor="middle"
                dominantBaseline="central"
                fontSize="0.75rem"
                fontWeight={600}
                fill="var(--foreground)"
              >
                {text}
              </text>
            </>
          )}
        </g>
      ))}
    </g>
  )
}

/** active와 payload는 Recharts가 그릴 때 넣어 준다. */
function DayTooltip({
  events,
  active,
  payload,
}: {
  events: EventPoint[]
  active?: boolean
  payload?: { payload: ChartRow }[]
}) {
  const row = payload?.[0]?.payload
  if (!active || !row) return null
  return (
    <div className="bg-foreground text-background rounded-xl px-3 py-2 text-sm">
      <p className="font-semibold">{koreanDate(row.day)}</p>
      {row.min !== null && <p className="tabular-nums">최저가 {formatGold(row.min)}</p>}
      {row.avg !== null && <p className="tabular-nums">평균 {formatGold(row.avg)}</p>}
      {events
        .filter((e) => kstDateOf(e.occurredAt) === row.day)
        .map((e) => (
          <p key={`${e.occurredAt}-${e.title}`} className="font-semibold">
            {e.title}
          </p>
        ))}
    </div>
  )
}
