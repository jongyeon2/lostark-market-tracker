import type { ReactNode } from 'react'

/** 입력 칸들이 함께 쓰는 모양. */
export const FIELD =
  'border-input bg-background placeholder:text-muted-foreground focus-visible:border-ring focus-visible:ring-ring/50 h-11 w-full min-w-0 rounded-xl border px-3.5 outline-none focus-visible:ring-[3px]'

/** 이름표가 붙은 입력 칸. 이름표를 눌러도 칸으로 들어간다. */
export function Field({ label, optional, children }: { label: string; optional?: boolean; children: ReactNode }) {
  return (
    <label className="block min-w-0">
      <span className="mb-1.5 block text-sm font-medium">
        {label}
        {optional && <span className="text-muted-foreground font-normal"> (비워도 됨)</span>}
      </span>
      {children}
    </label>
  )
}
