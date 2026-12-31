import { cn } from '@/lib/utils'

export type State = 'ok' | 'warn' | 'error' | 'none'

const ICONS: Record<State, { color: string; mark: string }> = {
  ok: { color: 'text-up', mark: 'M7 12.5l3.3 3.3L17 9' },
  warn: { color: 'text-warning', mark: 'M12 9v5M12 17.4v.1' },
  error: { color: 'text-destructive', mark: 'M8.5 8.5l7 7M15.5 8.5l-7 7' },
  none: { color: 'text-neutral', mark: 'M8 12h8' },
}

/** 상태 그림. 색만으로 뜻을 나타내지 않도록 모양이 다르고, 항상 옆에 글자를 함께 적는다. */
export function StateIcon({ state, className }: { state: State; className?: string }) {
  const { color, mark } = ICONS[state]
  return (
    <svg viewBox="0 0 24 24" aria-hidden className={cn('size-5 shrink-0', color, className)}>
      {state === 'warn' ? (
        <path d="M12 3.5 22 21H2z" fill="currentColor" stroke="currentColor" strokeWidth="3" strokeLinejoin="round" />
      ) : (
        <circle cx="12" cy="12" r="12" fill="currentColor" />
      )}
      <path
        d={mark}
        fill="none"
        className="stroke-background"
        strokeWidth="2.4"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  )
}
