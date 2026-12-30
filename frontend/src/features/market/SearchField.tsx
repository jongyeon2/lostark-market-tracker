import { Search } from 'lucide-react'

/** 아바타와 모험의 서에서 목록 안을 이름으로 찾는 칸. */
export function SearchField({
  label,
  placeholder,
  value,
  onChange,
}: {
  label: string
  placeholder: string
  value: string
  onChange: (value: string) => void
}) {
  return (
    <div className="relative min-w-0 flex-1">
      <Search className="text-muted-foreground pointer-events-none absolute top-1/2 left-4 size-4.5 -translate-y-1/2" aria-hidden="true" />
      <input
        type="search"
        enterKeyHint="search"
        aria-label={label}
        placeholder={placeholder}
        autoComplete="off"
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className="bg-card placeholder:text-muted-foreground focus-visible:ring-ring h-12 w-full rounded-xl border pr-3 pl-11 outline-none focus-visible:ring-2"
      />
    </div>
  )
}
