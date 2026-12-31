import { useState } from 'react'

import { cn } from '@/lib/utils'

export const ROW_ACTION =
  'hover:bg-accent focus-visible:ring-ring h-11 rounded-lg px-2.5 whitespace-nowrap focus-visible:ring-2 focus-visible:outline-none disabled:opacity-50 md:h-9'

/** 목록의 삭제 버튼. 잘못 눌러도 지워지지 않도록 그 자리에서 한 번 더 묻는다. */
export function DeleteButton({
  name,
  onDelete,
  disabled,
}: {
  /** 무엇을 지우는지. 목록의 삭제 버튼끼리 구분되도록 화면을 읽어 주는 프로그램에 알려 준다. */
  name: string
  onDelete: () => void
  disabled: boolean
}) {
  const [asking, setAsking] = useState(false)
  const [cancelled, setCancelled] = useState(false)

  if (!asking) {
    return (
      <button
        type="button"
        // 취소하면 누르던 자리로 초점을 돌려준다.
        autoFocus={cancelled}
        aria-label={`${name} 삭제`}
        onClick={() => setAsking(true)}
        className={cn(ROW_ACTION, 'text-destructive')}
      >
        삭제
      </button>
    )
  }
  return (
    <span className="flex items-center gap-1">
      <span className="text-sm whitespace-nowrap">지울까요?</span>
      <button
        type="button"
        autoFocus
        onClick={onDelete}
        disabled={disabled}
        className={cn(ROW_ACTION, 'bg-destructive hover:bg-destructive/90 font-semibold text-white')}
      >
        삭제
      </button>
      <button
        type="button"
        onClick={() => {
          setAsking(false)
          setCancelled(true)
        }}
        disabled={disabled}
        className={ROW_ACTION}
      >
        취소
      </button>
    </span>
  )
}
