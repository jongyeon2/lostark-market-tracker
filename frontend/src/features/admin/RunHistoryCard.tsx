import { useState } from 'react'

import { useIsWide } from '@/lib/useIsWide'
import type { CollectionRun } from '@/lib/schemas'
import { cn } from '@/lib/utils'

import { dayAndTime } from './adminText'
import { BarPicker } from './BarPicker'
import { countByState, historyBars, hourlyBars, STATE_LABELS, type RunState } from './collectionStatus'

// 색을 구분하기 어려워도 알 수 있도록 나쁠수록 막대가 짧다.
const BAR_STYLES: Record<RunState, string> = {
  ok: 'bg-up h-full',
  partial: 'bg-warning h-[72%]',
  failed: 'bg-destructive h-[45%]',
  gap: 'bg-neutral/50 h-[16%]',
}

const LEGEND_STYLES: Record<RunState, string> = {
  ok: 'bg-up h-4',
  partial: 'bg-warning h-3',
  failed: 'bg-destructive h-2',
  gap: 'bg-neutral/50 h-1',
}

/** 최근 24시간 수집 기록. PC는 수집 한 번이 막대 하나, 휴대폰은 한 시간이 막대 하나다. */
export function RunHistoryCard({ runs, now }: { runs: CollectionRun[]; now: number }) {
  const isWide = useIsWide()
  const all = historyBars(runs, now)
  const bars = isWide ? all : hourlyBars(all)
  const counts = countByState(all)
  // 고른 막대를 시각으로 기억한다. 순서로 기억하면 1분마다 새로 받을 때 다른 막대로 옮겨 간다.
  const [pickedAt, setPickedAt] = useState<number | null>(null)
  const pickedIndex = bars.findIndex((bar) => bar.at === pickedAt)
  const selected = pickedIndex === -1 ? bars.length - 1 : pickedIndex

  return (
    <section className="rounded-2xl border p-5 md:p-6">
      <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-2">
        <h2 className="text-lg font-bold">최근 24시간 수집 기록</h2>
        <ul className="flex flex-wrap gap-x-4 gap-y-1 text-sm">
          {(['ok', 'partial', 'failed', 'gap'] as const).map((state) => (
            <li key={state} className="flex items-center gap-1.5">
              <span aria-hidden className={cn('w-2 rounded-xs', LEGEND_STYLES[state])} />
              {STATE_LABELS[state]} {counts[state]}
            </li>
          ))}
        </ul>
      </div>
      <BarPicker
        count={bars.length}
        selected={selected}
        onSelect={(index) => setPickedAt(index === null ? null : bars[index].at)}
        label="최근 24시간 수집 기록"
        valueText={bars[selected].text}
        className="mt-5 h-14"
      >
        {bars.map((bar, index) => (
          <span key={bar.at} className="flex h-full flex-1 items-end px-px">
            <span
              className={cn('w-full rounded-xs', BAR_STYLES[bar.state], index === selected ? 'opacity-100' : 'opacity-70')}
            />
          </span>
        ))}
      </BarPicker>
      <div className="text-muted-foreground mt-2 flex justify-between text-sm">
        <span>{dayAndTime(bars[0].at)}</span>
        <span>{dayAndTime(bars[bars.length - 1].at)}</span>
      </div>
      <p className="bg-muted mt-3 rounded-xl px-4 py-2.5 font-medium">{bars[selected].text}</p>
    </section>
  )
}
