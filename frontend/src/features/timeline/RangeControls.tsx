import { useEffect, useRef, useState, type ReactNode } from 'react'

import { cn } from '@/lib/utils'

import { FIRST_DAY, PRESET_DAYS, type TimelineRange } from './useTimelineParams'

/** 기간 고르기: 7일, 30일, 90일 또는 날짜 직접 선택. */
export function RangeControls({
  range,
  today,
  onDays,
  onDates,
}: {
  range: TimelineRange
  today: string
  onDays: (days: number) => void
  onDates: (from: string, to: string) => void
}) {
  const custom = range.days === null
  /*
    끝나는 날이 시작하는 날보다 앞서면 반대쪽을 같은 날로 맞춘다. 28일을 천천히 치면 2일일 때 반대쪽이 먼저 당겨지므로,
    원래 날짜를 기억해 두었다가 다시 쓸 수 있게 되면 되돌린다. 칸을 벗어나면 잊는다.
  */
  const movedDate = useRef<string | null>(null)

  function changeFrom(from: string) {
    const to = movedDate.current ?? range.to
    movedDate.current = to
    onDates(from, from > to ? from : to)
  }

  function changeTo(to: string) {
    const from = movedDate.current ?? range.from
    movedDate.current = from
    onDates(to < from ? to : from, to)
  }

  return (
    <div className="flex flex-col gap-2 sm:items-end">
      <div className="bg-muted grid grid-cols-4 gap-1 rounded-xl p-1 sm:flex" role="group" aria-label="기간">
        {PRESET_DAYS.map((days) => (
          <RangeButton key={days} active={range.days === days} onClick={() => onDays(days)}>
            {days}일
          </RangeButton>
        ))}
        <RangeButton active={custom} onClick={() => onDates(range.from, range.to)}>
          직접 선택
        </RangeButton>
      </div>
      {custom && (
        <div className="flex items-center gap-2 text-sm" onBlur={() => (movedDate.current = null)}>
          <DateInput label="시작하는 날" value={range.from} max={today} onChange={changeFrom} />
          <span aria-hidden="true">~</span>
          <DateInput label="끝나는 날" value={range.to} max={today} onChange={changeTo} />
        </div>
      )}
    </div>
  )
}

function RangeButton({ active, onClick, children }: { active: boolean; onClick: () => void; children: ReactNode }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        'focus-visible:ring-ring h-10 rounded-lg px-1 text-sm font-semibold whitespace-nowrap transition-colors focus-visible:ring-2 focus-visible:outline-none sm:px-4',
        active ? 'bg-card text-primary shadow-xs' : 'text-muted-foreground hover:text-foreground',
      )}
    >
      {children}
    </button>
  )
}

function DateInput({
  label,
  value,
  max,
  onChange,
}: {
  label: string
  value: string
  max: string
  onChange: (value: string) => void
}) {
  /*
    28일을 치면 2를 친 순간에 이미 "2일"이라는 날짜가 된다. 그때 바로 기간을 바꾸면 치던 자리를 잃어 8일이 되므로,
    치는 동안에는 여기에만 두었다가 입력이 잠깐 멈추거나 칸을 벗어나면 기간에 반영한다.
  */
  const [draft, setDraft] = useState<string | null>(null)
  // 치던 날짜가 기간에 반영되면 비운다. 남겨 두면 뒤로 가기로 기간이 바뀌었을 때 그 날짜를 다시 넣는다.
  const [seen, setSeen] = useState(value)
  if (value !== seen) {
    setSeen(value)
    if (draft === value) setDraft(null)
  }
  const usable = draft !== null && draft !== value && draft >= FIRST_DAY && draft <= max

  useEffect(() => {
    if (!usable) return
    const timer = setTimeout(() => onChange(draft), 700)
    return () => clearTimeout(timer)
  }, [usable, draft, onChange])

  function leave() {
    if (usable) onChange(draft)
    setDraft(null)
  }

  return (
    <input
      type="date"
      aria-label={label}
      value={draft ?? value}
      min={FIRST_DAY}
      max={max}
      onChange={(e) => setDraft(e.target.value === value ? null : e.target.value)}
      onBlur={leave}
      className="bg-card focus-visible:ring-ring h-10 min-w-0 flex-1 rounded-lg border px-2 tabular-nums outline-none focus-visible:ring-2"
    />
  )
}
