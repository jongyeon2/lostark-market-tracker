import type { ReactNode } from 'react'

import { cn } from '@/lib/utils'

/** 여러 개 가운데 하나를 고르는 둥근 버튼. 홈의 분류와 주문서 등급, 아바타의 부위, 관리자의 이벤트 종류에 쓴다. */
export function PillButton({
  active,
  onClick,
  className,
  children,
}: {
  active: boolean
  onClick: () => void
  className?: string
  children: ReactNode
}) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        'focus-visible:ring-ring focus-visible:ring-offset-background flex h-11 shrink-0 items-center justify-center gap-2 rounded-full px-4.5 font-semibold whitespace-nowrap transition-colors',
        'focus-visible:ring-2 focus-visible:ring-offset-2 focus-visible:outline-none',
        active ? 'bg-primary text-primary-foreground' : 'bg-muted hover:bg-border',
        className,
      )}
    >
      {children}
    </button>
  )
}
