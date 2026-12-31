import { useState } from 'react'

import { koreanDate } from '@/lib/dateText'
import { cn } from '@/lib/utils'

import { BarPicker } from './BarPicker'
import type { VisitorDay } from './visitorDays'

/** 최근 14일의 방문자 수. 세기 시작하기 전의 날은 막대를 비워 둔다. */
export function VisitorsCard({ days }: { days: VisitorDay[] }) {
  const [pickedDate, setPickedDate] = useState<string | null>(null)
  const pickedIndex = days.findIndex((day) => day.date === pickedDate)
  const selected = pickedIndex === -1 ? days.length - 1 : pickedIndex
  const max = Math.max(1, ...days.map((day) => day.visitors ?? 0))
  const text = describe(days[selected])

  return (
    <section className="rounded-2xl border p-5 md:p-6">
      <div className="flex items-baseline justify-between gap-4">
        <h2 className="text-lg font-bold">방문자</h2>
        <span className="font-semibold tabular-nums">{text}</span>
      </div>
      <BarPicker
        count={days.length}
        selected={selected}
        onSelect={(index) => setPickedDate(index === null ? null : days[index].date)}
        label="최근 14일 방문자"
        valueText={text}
        className="mt-5 h-44 border-b"
      >
        {days.map((day, index) => (
          <span key={day.date} className="flex h-full flex-1 items-end px-[3px]">
            {day.visitors !== null && (
              <span
                style={{ height: `max(2px, ${(day.visitors / max) * 100}%)` }}
                className={cn(
                  'w-full rounded-t-sm',
                  index === days.length - 1 ? 'bg-primary' : 'bg-neutral/35',
                  index === selected && index !== days.length - 1 && 'bg-neutral/70',
                )}
              />
            )}
          </span>
        ))}
      </BarPicker>
      <div className="text-muted-foreground mt-2 flex justify-between text-sm">
        <span>{koreanDate(days[0].date)}</span>
        <span>오늘</span>
      </div>
    </section>
  )
}

function describe(day: VisitorDay): string {
  return `${koreanDate(day.date)}, ${day.visitors === null ? '기록 없음' : `${day.visitors.toLocaleString()}명`}`
}
