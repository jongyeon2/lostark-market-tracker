import { Check, ChevronDown } from 'lucide-react'

import { useIsWide } from '@/lib/useIsWide'
import { cn } from '@/lib/utils'

/** 대륙 하나(또는 전체)와 그 안에서 모은 수집품의 수. */
export interface ContinentProgress {
  name: string
  done: number
  total: number
}

/** 대륙 고르기. 넓은 화면은 왼쪽 목록이고(1920×1080에 21줄이 모두 들어간다), 휴대폰은 21줄을 늘어놓으면 수집품이 한참 아래로 밀려 펼침 목록을 쓴다. */
export function ContinentPicker({
  continents,
  selected,
  onSelect,
}: {
  continents: readonly ContinentProgress[]
  selected: string
  onSelect: (name: string) => void
}) {
  const wide = useIsWide()

  if (!wide) {
    return (
      <div className="relative">
        <select
          aria-label="대륙"
          value={selected}
          onChange={(e) => onSelect(e.target.value)}
          className="bg-card focus-visible:ring-ring h-12 w-full appearance-none rounded-xl border pr-10 pl-4 font-semibold outline-none focus-visible:ring-2"
        >
          {continents.map((c) => (
            <option key={c.name} value={c.name}>
              {c.name} {c.done} / {c.total}
            </option>
          ))}
        </select>
        <ChevronDown className="pointer-events-none absolute top-1/2 right-3.5 size-4 -translate-y-1/2" aria-hidden="true" />
      </div>
    )
  }

  return (
    <nav aria-label="대륙" className="bg-card sticky top-20 max-h-[calc(100dvh-6rem)] overflow-y-auto rounded-2xl border p-3">
      <h2 className="px-3 pt-1 pb-2 font-bold">대륙</h2>
      <ul>
        {continents.map((c) => {
          const active = c.name === selected
          return (
            <li key={c.name}>
              <button
                type="button"
                aria-current={active || undefined}
                onClick={() => onSelect(c.name)}
                className={cn(
                  'focus-visible:ring-ring flex h-9 w-full items-center justify-between gap-2 rounded-xl px-3 text-left font-medium transition-colors focus-visible:ring-2 focus-visible:outline-none focus-visible:ring-inset',
                  active ? 'bg-selected text-primary font-semibold' : 'hover:bg-muted',
                )}
              >
                {c.name}
                <span
                  className={cn(
                    'flex items-center gap-1 text-sm font-medium tabular-nums',
                    active || c.done > 0 ? 'text-primary' : 'text-muted-foreground',
                  )}
                >
                  {c.done === c.total && <Check className="size-4" strokeWidth={3} aria-hidden="true" />}
                  {c.done} / {c.total}
                </span>
              </button>
            </li>
          )
        })}
      </ul>
    </nav>
  )
}
