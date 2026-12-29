import { Button } from '@/components/ui/button'

// 제어되는 기간 선택기(D-04, TIME-05): 프리셋 버튼 + KST 기준의 네이티브 날짜 입력.
// 라우터나 쿼리 상태를 갖지 않는다. TimelinePage가 useTimelineParams에 연결한다.
// 9시간 어긋남 방지 원칙(Phase-7 D-09)을 입력 경계에서 지킨다. 사용자는 KST 달력 날짜를 보고
// 고치지만 내보내는 from/to는 UTC 시점이다.

const DAY_MS = 24 * 60 * 60 * 1000
const PRESETS = [7, 30, 90] as const

// UTC 시점의 KST 달력 날짜(YYYY-MM-DD). en-CA는 YYYY-MM-DD 순서를 바로 준다.
const kstDateFormatter = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Seoul' })
function toKstDate(iso: string): string {
  return kstDateFormatter.format(new Date(iso))
}

function spanDays(from: string, to: string): number {
  return (new Date(to).getTime() - new Date(from).getTime()) / DAY_MS
}

const dateInputClass =
  'h-9 rounded-md border border-input bg-transparent px-3 text-sm shadow-xs outline-none focus-visible:border-ring focus-visible:ring-ring/50 focus-visible:ring-[3px]'

export function RangeControls({
  from,
  to,
  onRangeChange,
}: {
  from: string
  to: string
  onRangeChange: (fromIso: string, toIso: string) => void
}) {
  const span = spanDays(from, to)
  const activePreset = PRESETS.find((n) => Math.abs(span - n) <= 1) ?? null

  const applyPreset = (n: number) => {
    const now = Date.now()
    onRangeChange(new Date(now - n * DAY_MS).toISOString(), new Date(now).toISOString())
  }

  // 고른 KST 달력 날짜를 KST 하루 경계의 UTC 시점으로 되돌려 9시간 어긋남을 막는다. to <= from인
  // 선택은 일부러 막지 않는다. 요청까지 가야 TimelinePage가 별도의 400 상태를 보여줄 수
  // 있다(ROADMAP 완료조건 #5, D-09).
  const onFromDate = (v: string) => {
    if (!v) return
    onRangeChange(new Date(`${v}T00:00:00+09:00`).toISOString(), to)
  }
  const onToDate = (v: string) => {
    if (!v) return
    onRangeChange(from, new Date(`${v}T23:59:59+09:00`).toISOString())
  }

  return (
    <div className="flex flex-wrap items-end gap-4">
      <div className="flex items-center gap-2" role="group" aria-label="기간 프리셋">
        {PRESETS.map((n) => {
          const active = activePreset === n
          return (
            <Button
              key={n}
              type="button"
              size="sm"
              variant={active ? 'outline' : 'secondary'}
              data-active={active || undefined}
              aria-pressed={active}
              className={active ? 'border-primary text-primary' : undefined}
              onClick={() => applyPreset(n)}
            >
              {n}일
            </Button>
          )
        })}
      </div>
      <div className="flex items-end gap-2">
        <label className="flex flex-col gap-1 text-sm font-semibold">
          시작일
          <input
            type="date"
            value={toKstDate(from)}
            onChange={(e) => onFromDate(e.target.value)}
            className={dateInputClass}
          />
        </label>
        <label className="flex flex-col gap-1 text-sm font-semibold">
          종료일
          <input
            type="date"
            value={toKstDate(to)}
            onChange={(e) => onToDate(e.target.value)}
            className={dateInputClass}
          />
        </label>
      </div>
    </div>
  )
}
