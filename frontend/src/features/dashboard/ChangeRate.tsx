import { changeRateColorClass } from '@/features/impact/impactFormat'
import { cn } from '@/lib/utils'

/** 24시간 전과 비교한 등락. 색을 구분하기 어려워도 알 수 있도록 화살표를 함께 쓴다. */
export function ChangeRate({ rate, className }: { rate: number | null; className?: string }) {
  if (rate === null) {
    return (
      <span className={cn('text-muted-foreground', className)}>
        <span aria-hidden="true">–</span>
        <span className="sr-only">비교할 가격 없음</span>
      </span>
    )
  }
  // 화면에는 0.1%까지만 나온다. 먼저 반올림해야 "0.0%"에 화살표나 색이 붙지 않는다.
  const rounded = Math.round(rate * 1000) / 1000
  return (
    <span
      className={cn(
        'inline-flex items-center gap-1 font-medium whitespace-nowrap tabular-nums',
        changeRateColorClass(rounded),
        className,
      )}
    >
      {rounded !== 0 && (
        <svg viewBox="0 0 10 8" className="h-[0.6em] w-[0.75em]" fill="currentColor" aria-hidden="true">
          <path d={rounded > 0 ? 'M5 0 10 8H0Z' : 'M5 8 0 0h10Z'} />
        </svg>
      )}
      {rounded !== 0 && <span className="sr-only">{rounded > 0 ? '상승' : '하락'}</span>}
      {(Math.abs(rounded) * 100).toFixed(1)}%
    </span>
  )
}
