import { useRef } from 'react'
import { Search, X } from 'lucide-react'

// 가장 자주 찾는 각인서(시안에서 정한 세 가지).
const QUICK_WORDS = ['아드레날린', '예리한 둔기', '돌격대장']

/** 홈 맨 위의 검색. 입력하는 대로 아래 표가 바뀐다. */
export function PriceSearch({ query, onQuery }: { query: string; onQuery: (query: string) => void }) {
  const inputRef = useRef<HTMLInputElement>(null)

  function clear() {
    onQuery('')
    // 지우기 버튼은 사라지므로 이어서 입력할 수 있게 초점을 입력칸으로 옮긴다.
    inputRef.current?.focus()
  }

  return (
    <div className="flex flex-col gap-4 md:items-center md:gap-5 md:pt-4">
      <h1 className="text-2xl font-bold md:text-4xl">어떤 시세를 찾으세요?</h1>
      <div className="relative w-full max-w-[42.5rem]">
        <Search className="text-primary pointer-events-none absolute top-1/2 left-5 size-5 -translate-y-1/2" aria-hidden="true" />
        <input
          ref={inputRef}
          type="text"
          inputMode="search"
          enterKeyHint="search"
          aria-label="품목 검색"
          placeholder="각인서, 보석, 재료 이름으로 검색"
          autoComplete="off"
          value={query}
          onChange={(e) => onQuery(e.target.value)}
          className="border-primary bg-card placeholder:text-muted-foreground focus-visible:ring-ring h-13 w-full rounded-full border-2 pr-13 pl-13 outline-none focus-visible:ring-2 md:h-15 md:text-lg"
        />
        {query !== '' && (
          <button
            type="button"
            aria-label="검색어 지우기"
            onClick={clear}
            className="text-muted-foreground hover:text-foreground focus-visible:ring-ring absolute top-1/2 right-4 flex size-9 -translate-y-1/2 items-center justify-center rounded-full focus-visible:ring-2 focus-visible:outline-none"
          >
            <X className="size-5" aria-hidden="true" />
          </button>
        )}
      </div>
      <div className="hidden items-center gap-2 md:flex">
        <span className="text-muted-foreground mr-1 text-sm">바로 찾기</span>
        {QUICK_WORDS.map((word) => (
          <button
            key={word}
            type="button"
            onClick={() => onQuery(word)}
            className="bg-card hover:bg-muted focus-visible:ring-ring h-11 rounded-full border px-4 text-sm font-medium transition-colors focus-visible:ring-2 focus-visible:outline-none"
          >
            {word}
          </button>
        ))}
      </div>
    </div>
  )
}
