import { toEpochMs } from '@/lib/formatKst'
import type { PriceSummary } from '@/lib/schemas'

import { trendColor } from './trendColor'

const WIDTH = 96
const HEIGHT = 28
const PADDING = 3
const WEEK_MS = 7 * 24 * 60 * 60 * 1000

/*
  표의 한 칸에 들어가는 7일 그래프. 표에 수십 개가 함께 나오므로 차트 라이브러리 대신 SVG 선 하나로 그린다.
  가로는 항상 7일이다. 시세가 이틀치뿐인 품목은 오른쪽 끝에만 선이 그려져, 다른 줄과 기간을 헷갈리지 않는다.
*/
export function Sparkline({ price }: { price: PriceSummary }) {
  const prices = price.trend.map((p) => p.minPrice)
  const min = Math.min(...prices)
  const range = Math.max(...prices) - min
  const end = toEpochMs(price.collectedAt)

  const points = price.trend.map((p) => {
    const x = PADDING + (1 - (end - toEpochMs(p.collectedAt)) / WEEK_MS) * (WIDTH - PADDING * 2)
    // 7일 내내 같은 값이면 가운데에 평평하게 그린다.
    const y = range === 0 ? HEIGHT / 2 : PADDING + (1 - (p.minPrice - min) / range) * (HEIGHT - PADDING * 2)
    return { x: Math.max(PADDING, x), y }
  })
  const last = points[points.length - 1]
  const color = trendColor(price)

  return (
    <svg
      viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
      className="inline-block h-7 w-24"
      role="img"
      aria-label={`${prices[0].toLocaleString('ko-KR')}에서 ${price.minPrice.toLocaleString('ko-KR')}`}
    >
      {points.length === 1 ? (
        <circle cx={last.x} cy={last.y} r={2.5} fill={color} />
      ) : (
        <polyline
          points={points.map((p) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' ')}
          fill="none"
          stroke={color}
          strokeWidth={2}
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      )}
    </svg>
  )
}
