import * as React from 'react'

import { cn } from '@/lib/utils'

// 직접 작성한 shadcn new-york `textarea` 블록(Windows shadcn CLI의 @ 디렉터리 버그, UI-SPEC
// Registry Safety).
// input.tsx와 같은 관례를 따른다. 관리자 CRUD 폼의 선택 입력란인 설명에 쓴다(D-07).
function Textarea({ className, ...props }: React.ComponentProps<'textarea'>) {
  return (
    <textarea
      data-slot="textarea"
      className={cn(
        'border-input placeholder:text-muted-foreground focus-visible:border-ring focus-visible:ring-ring/50 aria-invalid:ring-destructive/20 aria-invalid:border-destructive flex field-sizing-content min-h-16 w-full rounded-md border bg-transparent px-3 py-2 text-base shadow-xs transition-[color,box-shadow] outline-none focus-visible:ring-[3px] disabled:cursor-not-allowed disabled:opacity-50 md:text-sm',
        className,
      )}
      {...props}
    />
  )
}

export { Textarea }
