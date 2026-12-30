/** 동전 그림과 가격. 아바타 카드와 모험의 서 수집품에 쓴다. */
export function GoldPrice({ value }: { value: number }) {
  return (
    <span className="flex items-center gap-1.5 text-xl font-bold tabular-nums">
      <span className="size-4 shrink-0 rounded-full border-2 border-amber-600 bg-amber-400" aria-hidden="true" />
      {value.toLocaleString('ko-KR')}
      <span className="sr-only">골드</span>
    </span>
  )
}
