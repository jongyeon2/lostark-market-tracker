import type { KeyboardEvent, PointerEvent, ReactNode } from 'react'

import { cn } from '@/lib/utils'

/*
  막대 여러 개 가운데 하나를 고르는 줄. 마우스를 올리거나, 손가락으로 누르거나, 방향키로 옮긴다. 막대는 폭이 몇 px뿐이라
  막대마다 버튼을 두지 않고 줄 전체가 누르는 자리가 된다. 막대들은 폭이 모두 같아야 한다.

  마우스가 나가면 고른 것을 푼다. 지나가다 스친 막대가 계속 골라져 있으면 그 값을 지금 값으로 잘못 읽는다. 손가락은 떼는
  순간 나간 것으로 처리되므로 풀지 않는다.
*/
export function BarPicker({
  count,
  selected,
  onSelect,
  label,
  valueText,
  className,
  children,
}: {
  count: number
  selected: number
  /** null이면 고른 것을 푼다. */
  onSelect: (index: number | null) => void
  label: string
  /** 고른 막대의 설명. 화면을 읽어 주는 프로그램이 읽는다. */
  valueText: string
  className?: string
  children: ReactNode
}) {
  const select = (index: number) => onSelect(Math.min(count - 1, Math.max(0, index)))

  function pick(event: PointerEvent<HTMLDivElement>) {
    const { left, width } = event.currentTarget.getBoundingClientRect()
    select(Math.floor(((event.clientX - left) / width) * count))
  }

  function move(event: KeyboardEvent) {
    const target = {
      ArrowLeft: selected - 1,
      ArrowDown: selected - 1,
      ArrowRight: selected + 1,
      ArrowUp: selected + 1,
      Home: 0,
      End: count - 1,
    }[event.key]
    if (target === undefined) return
    event.preventDefault()
    select(target)
  }

  return (
    <div
      role="slider"
      tabIndex={0}
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={count - 1}
      aria-valuenow={selected}
      aria-valuetext={valueText}
      onPointerDown={pick}
      onPointerMove={pick}
      onPointerLeave={(event) => event.pointerType === 'mouse' && onSelect(null)}
      onKeyDown={move}
      className={cn(
        'focus-visible:ring-ring flex cursor-pointer touch-pan-y items-end rounded-sm focus-visible:ring-2 focus-visible:ring-offset-4 focus-visible:outline-none',
        className,
      )}
    >
      {children}
    </div>
  )
}
