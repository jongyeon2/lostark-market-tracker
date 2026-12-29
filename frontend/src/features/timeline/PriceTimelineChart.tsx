import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'

import { formatKst, toEpochMs } from '@/lib/formatKst'
import type { EventPoint, Timeline } from '@/lib/schemas'
import { EVENT_MARKERS, MARKER_DASH, MARKER_STROKE_WIDTH } from '@/features/timeline/eventMarkers'

// 대표 시각화(TIME-02/03/04): 선택한 품목의 시간별 가격 위에 이벤트 마커를 겹쳐 그린다. 9시간
// 어긋남 방지(Phase-7 D-09): x축 위치는 원래 UTC epoch ms이고 라벨만 KST다. 시점을 손으로 옮기지
// 않는다. 인과가 아니라 상관이다. 문구는 이벤트가 가격을 움직였다고 말하지 않는다(그 안내는
// 대시보드의 CorrelationBanner가 맡는다).
//
// 서로 다른 두 측정값을 별개의 시리즈로 그리고, 절대 한 선으로 잇지 않는다(Phase 17.4 D-02).
//   • 백필 일평균(거래가): 이어지는 바탕선(connectNulls). 체결 일평균이며 서버가 꺼져 있던 공백을
//     메워 어떤 기간도 이어져 보인다(D-04 항상 켜짐).
//   • 실측 최저호가: 다른 측정값(실시간 최저 호가, 여기서는 일평균)을 구분되는 색의 마커로 그 위에
//     겹친다. 최저 호가와 체결 평균을 이으면 경계에 가짜 단차가 생긴다.

interface ChartRow {
  t: number
  price?: number | null // 실측 최저호가(일별). 백필만 있는 날은 undefined
  sampleCount?: number | null
  avg?: number | null // 백필 일평균(거래가). 스냅샷만 있는 시점은 undefined
}

// 두 측정값을 색(과 백필 범례 라벨)으로 구분하도록 서로 다른 색을 쓰고, 절대 합치지 않는다.
// 실측=파랑(호가), 백필=주황(거래 평균).
// 다크모드(2026-07-20): hex → 토큰. Recharts는 SVG stroke/fill로 넘기므로 CSS 변수가 그대로 먹는다.
const MIN_COLOR = 'var(--chart-min)'
const BACKFILL_COLOR = 'var(--chart-backfill)'

// y축 눈금용 짧은 한국어 골드 표기(예: 1250000 -> '125만').
const compactGold = new Intl.NumberFormat('ko-KR', { notation: 'compact' })

// x축 눈금용 KST 월/일. 위치는 UTC 시점 그대로이고 라벨만 KST다.
const kstMonthDay = new Intl.DateTimeFormat('en-US', {
  timeZone: 'Asia/Seoul',
  month: 'numeric',
  day: 'numeric',
})

// 백필 statDate("YYYY-MM-DD", KST)를 KST 자정의 epoch ms에 놓는다. 차트의 나머지와 같은 방식이다:
// 위치는 그 KST 자정의 실제 UTC 시점이고 축 라벨만 KST다.
function kstMidnightEpochMs(statDate: string): number {
  return Date.parse(`${statDate}T00:00:00+09:00`)
}

interface PriceTooltipProps {
  // active/payload는 Recharts가 렌더링할 때 cloneElement로 넣어 준다.
  active?: boolean
  payload?: Array<{ payload?: ChartRow }>
}

// Recharts는 차트마다 Tooltip이 하나뿐이라 가격 선이 커스텀 content 컴포넌트를 쓴다(마커의 hover
// 표시는 별도의 SVG <title>이라 Tooltip이 하나뿐인 제약과 충돌하지 않는다). 가리킨 지점에 있는
// 측정값을 보여주며, 각각 무엇인지 정직하게 라벨을 붙인다(D-02).
function PriceTooltip({ active, payload }: PriceTooltipProps) {
  if (!active || !payload || payload.length === 0) return null
  const row = payload[0]?.payload
  if (!row) return null
  return (
    <div className="bg-popover text-popover-foreground rounded-md border px-3 py-2 text-sm shadow-md">
      <p className="text-muted-foreground">{formatKst(row.t)} KST</p>
      {row.price != null && (
        <p className="font-semibold tabular-nums">
          <span className="text-muted-foreground font-normal">최저가 </span>
          {row.price.toLocaleString('ko-KR')} G{row.sampleCount != null ? ` (${row.sampleCount}개 평균)` : ''}
        </p>
      )}
      {row.avg != null && (
        <p className="font-semibold tabular-nums">
          <span className="text-muted-foreground font-normal">평균 거래가 </span>
          {Math.round(row.avg).toLocaleString('ko-KR')} G
        </p>
      )}
    </div>
  )
}

// 마커 hover 표시(D-02): 마커 높이만큼의 투명한 SVG 영역에 네이티브 <title> 자식을 넣어, 올리면
// 브라우저가 "{이벤트 제목} · {KST}"를 보여준다. Recharts의 Tooltip이 하나뿐인 제약(가격 선이
// 쓴다)을 피하면서 차트에 글자를 늘어놓지 않는다.
function MarkerLabel({
  ev,
  viewBox,
}: {
  ev: EventPoint
  // 이 요소를 label로 쓰면 Recharts가 cloneElement로 viewBox를 넣어 준다.
  viewBox?: { x?: number; y?: number; width?: number; height?: number }
}) {
  if (!viewBox || viewBox.x == null) return null
  const x = viewBox.x
  const y = viewBox.y ?? 0
  const height = viewBox.height ?? 0
  return (
    <g>
      <rect
        x={x - 5}
        y={y}
        width={10}
        height={height}
        fill="transparent"
        style={{ pointerEvents: 'all', cursor: 'help' }}
      >
        <title>{`${ev.title} · ${formatKst(ev.occurredAt)} KST`}</title>
      </rect>
    </g>
  )
}

export function PriceTimelineChart({
  snapshots,
  events,
  backfill,
}: Pick<Timeline, 'snapshots' | 'events' | 'downsampled' | 'bucketWidth' | 'backfill'>) {
  // 두 시리즈를 x 기준으로 데이터셋 하나에 합치되 dataKey는 따로 둔다(price와 avg). 그래서
  // Recharts가 둘을 한 선으로 잇지 않는다(D-02). 스냅샷은 UTC 시점에, 백필한 날은 KST 자정에
  // 놓인다.
  const byT = new Map<number, ChartRow>()
  for (const s of snapshots) {
    const t = toEpochMs(s.collectedAt)
    const row = byT.get(t) ?? { t }
    row.price = s.minPrice
    row.sampleCount = s.sampleCount
    byT.set(t, row)
  }
  for (const b of backfill) {
    const t = kstMidnightEpochMs(b.statDate)
    const row = byT.get(t) ?? { t }
    row.avg = b.avgPrice
    byT.set(t, row)
  }
  const rows: ChartRow[] = [...byT.values()].sort((a, b) => a.t - b.t)

  return (
    <ResponsiveContainer width="100%" height={360} minHeight={280}>
      <LineChart data={rows} margin={{ top: 16, right: 16, bottom: 8, left: 8 }}>
        <CartesianGrid vertical={false} stroke="var(--border)" strokeDasharray="3 3" />
        <XAxis
          type="number"
          scale="time"
          dataKey="t"
          domain={['dataMin', 'dataMax']}
          tickFormatter={(ms: number) => kstMonthDay.format(new Date(ms))}
          tick={{ fontSize: 14, fill: 'var(--muted-foreground)' }}
        />
        <YAxis
          width={56}
          tickFormatter={(v: number) => compactGold.format(v)}
          tick={{ fontSize: 14, fill: 'var(--muted-foreground)' }}
        />
        <Tooltip content={<PriceTooltip />} />
        <Legend
          verticalAlign="top"
          height={28}
          formatter={(value: string) => <span className="text-muted-foreground text-sm">{value}</span>}
        />
        {/* 백필 일평균(거래가): 이어지는 바탕선. connectNulls가 서버가 꺼져 있던 날을 이어 기간이
            끊기지 않게 한다(D-04 항상 켜짐). 실측과는 색도 측정값도 다르다(D-02).
            점은 데이터 밀도에 따라 켠다(최저가 선과 같다, quick 260630-h16). 백필이 하루치뿐인
            품목은 점이 하나여서 점 없는 선으로는 아무것도 그려지지 않는다. 점을 켜 두면 그 하나(와
            듬성듬성한 시리즈)가 보이고, 아주 촘촘한 기간에서만 꺼진다. */}
        <Line
          type="monotone"
          dataKey="avg"
          name="평균 거래가"
          stroke={BACKFILL_COLOR}
          strokeWidth={2}
          dot={backfill.length > 60 ? false : { r: 2.5, fill: BACKFILL_COLOR }}
          activeDot={{ r: 4 }}
          connectNulls
          isAnimationActive={false}
        />
        {/* 실측 최저호가: 다른 측정값을 구분되는 색의 점으로 겹친다. dataKey를 따로 두고
            connectNulls=false라 백필 선과 이어지지 않는다(섞지 않음, D-02). 점은 데이터 밀도에 따라
            켜므로(quick 260630-h16) 듬성듬성하거나 하루뿐인 데이터도 보인다. */}
        <Line
          type="monotone"
          dataKey="price"
          name="최저가"
          stroke={MIN_COLOR}
          strokeWidth={1.5}
          dot={rows.length > 60 ? false : { r: 2.5 }}
          activeDot={{ r: 4 }}
          connectNulls={false}
          isAnimationActive={false}
        />
        {/* TIME-04: 기간 안의 이벤트마다 eventType 색의 세로 점선 마커를 하나씩 그린다. 점선이라
            색만이 아니라 모양으로도 실선인 가격 선과 구분된다(접근성). */}
        {events.map((ev, i) => (
          <ReferenceLine
            key={i}
            x={toEpochMs(ev.occurredAt)}
            stroke={EVENT_MARKERS[ev.eventType].color}
            strokeDasharray={MARKER_DASH}
            strokeWidth={MARKER_STROKE_WIDTH}
            ifOverflow="extendDomain"
            label={<MarkerLabel ev={ev} />}
          />
        ))}
      </LineChart>
    </ResponsiveContainer>
  )
}
