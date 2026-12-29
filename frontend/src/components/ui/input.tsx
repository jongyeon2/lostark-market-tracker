import * as React from 'react'

import { cn } from '@/lib/utils'

// 직접 작성한 shadcn new-york `input` 블록(Windows shadcn CLI의 @ 디렉터리 버그, UI-SPEC Registry
// Safety).
// button.tsx/card.tsx의 관례를 따른다: 함수 컴포넌트, data-slot, cn(base, className), 토큰 기반
// 테두리·포커스(border-input, --ring). 관리자 로그인·CRUD 폼(D-07 인라인 폼)과 거래소 검색
// 화면(AvatarPage, AdventurePage)에서 쓴다.
function Input({ className, type, ...props }: React.ComponentProps<'input'>) {
  return (
    <input
      type={type}
      data-slot="input"
      className={cn(
        'file:text-foreground placeholder:text-muted-foreground selection:bg-primary selection:text-primary-foreground border-input flex h-9 w-full min-w-0 rounded-md border bg-transparent px-3 py-1 text-base shadow-xs transition-[color,box-shadow] outline-none file:inline-flex file:h-7 file:border-0 file:bg-transparent file:text-sm file:font-medium disabled:pointer-events-none disabled:cursor-not-allowed disabled:opacity-50 md:text-sm',
        'focus-visible:border-ring focus-visible:ring-ring/50 focus-visible:ring-[3px]',
        'aria-invalid:ring-destructive/20 aria-invalid:border-destructive',
        className,
      )}
      {...props}
    />
  )
}

export { Input }
