import { Fragment } from 'react'
import { ChevronLeft, ChevronRight } from 'lucide-react'

import { Button } from '@/components/ui/button'

/** 거래소가 한 번에 주는 개수. 바꿀 수 없다. */
export const PAGE_SIZE = 10
const BUTTON = 'h-11 min-w-9 rounded-xl px-1 tabular-nums sm:min-w-11'

/** 쪽 번호. 쪽이 수백 개여도 넘치지 않도록 처음, 끝, 지금 쪽 주변만 보여 준다. */
export function Pagination({
  page,
  totalCount,
  onPageChange,
}: {
  page: number
  totalCount: number
  onPageChange: (page: number) => void
}) {
  const totalPages = Math.max(1, Math.ceil(totalCount / PAGE_SIZE))
  if (totalPages <= 1) return null

  // 처음, 지금 쪽과 그 양옆, 끝. 한 목록으로 그려야 누른 번호 버튼이 그대로 남아 키보드 초점을 잃지 않는다.
  const numbers = [...new Set([1, page - 1, page, page + 1, totalPages])].filter((n) => n >= 1 && n <= totalPages)

  return (
    <nav className="flex items-center justify-center gap-0.5 sm:gap-1" aria-label="페이지 이동">
      <Button
        variant="outline"
        className={BUTTON}
        onClick={() => onPageChange(page - 1)}
        disabled={page <= 1}
        aria-label="이전 페이지"
      >
        <ChevronLeft className="size-4" />
      </Button>

      {numbers.map((n, i) => (
        <Fragment key={n}>
          {i > 0 && n - numbers[i - 1] > 1 && <span className="text-muted-foreground text-sm">…</span>}
          <PageButton n={n} active={n === page} onClick={onPageChange} />
        </Fragment>
      ))}

      <Button
        variant="outline"
        className={BUTTON}
        onClick={() => onPageChange(page + 1)}
        disabled={page >= totalPages}
        aria-label="다음 페이지"
      >
        <ChevronRight className="size-4" />
      </Button>
    </nav>
  )
}

function PageButton({
  n,
  active,
  onClick,
}: {
  n: number
  active: boolean
  onClick: (page: number) => void
}) {
  return (
    <Button
      variant={active ? 'default' : 'outline'}
      className={BUTTON}
      aria-current={active ? 'page' : undefined}
      onClick={() => onClick(n)}
    >
      {n}
    </Button>
  )
}
