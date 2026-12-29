import { Link } from 'react-router-dom'
import { LineChart } from 'lucide-react'

import { useCollectionHealth, useLatestPrice } from '@/lib/queries'
import { deriveCollectionEmptyKind } from '@/lib/collectionEmptyState'
import { Card } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { ItemIcon } from '@/features/_shared/ItemIcon'
import { RoleBadge } from '@/features/_shared/RoleBadge'
import { formatKst } from '@/lib/formatKst'
import { cn } from '@/lib/utils'
import type { TrackedItem } from '@/lib/schemas'
import { itemLabel } from '@/features/_shared/itemLabel'

/*
  ItemCard: 활성 품목 하나를 전체 너비의 가로 행 하나로 보여준다(17.1 D-12). 왼쪽은
  [ItemIcon][이름][RoleBadge], 오른쪽은 [minPrice 골드][수집 시각]이다. 식별 정보(displayName)는
  이미 로드된 useItems() 목록에서 오므로 항상 보인다. 최신가 영역은 카드마다 자체
  useLatestPrice(item.id)를 실행한다(카드별 fan-out, D-03). React Query가 요청마다 따로 병렬
  실행·캐시·재시도하므로, 한 품목의 최신가 조회가 실패해도 다른 행이나 관리자 상태 카드를 가리지
  않는다(D-04, D-07, D-08). 가격 영역은 세 가지 비동기 상태를 직접 나눈다(공용 <AsyncBoundary>를
  일부러 쓰지 않는다). 404나 첫 수집 전은 화면 전체의 큰 '다시 불러오기' ErrorState가 아니라 카드
  안의 작은 한 줄로 보인다(최초 수집 전은 빈 상태에 가깝다).

  카드의 미수집 문구는 관리자 상태 카드와 같은 useCollectionHealth()를 쓴다(React Query가 같은
  queryKey를 합쳐 추가 요청이 없다). 파이프라인이 살아 있는지는 collectionEmptyState.ts에 묻는다:
  수집기가 돌고 있으면(SUCCESS/PARTIAL/…) '최저가 수집 중', NO_RUNS/실패일 때만 '데이터 없음'.

  Phase 16(CARD-01/CARD-02): 의미 없는 카테고리 코드 줄은 제거했다(다시 넣지 말 것).

  🔑 Phase 28(DASH-02/DASH-03): 카드는 더는 하나의 큰 <Link>가 아니다. 클릭하면 품목이 선택되어
  대시보드 아래에 그 품목의 이벤트 영향이 보이고, 타임라인은 작은 차트 링크로 옮겼다.
  둘은 중첩이 아니라 형제다. <button> 안의 <Link>(또는 그 반대)는 잘못된 HTML이라 브라우저마다 복구
  방식이 다르고, 키보드 탭 순서가 깨지고, 스크린 리더는 컨트롤 두 개를 하나로 읽는다. 둘 다 기본
  요소로 남겨 두어 차트 링크에서는 Ctrl/가운데 클릭 새 탭, Enter, 우클릭 메뉴가 그대로 동작한다.

  선택 상태를 색만으로 나타내지 않는다(D-01). 테두리 + 배경 + aria-pressed도 함께 쓴다. 강조색
  blue-600은 focus-visible 링 전용으로 남겨 둔다.
  읽기 전용: 재정렬도 폴링도 쓰기 기능도 없다.
*/
export function ItemCard({
  item,
  selected,
  onSelect,
}: {
  item: TrackedItem
  selected: boolean
  onSelect: (id: number) => void
}) {
  const { status, data } = useLatestPrice(item.id)
  // 공유 상태 훅(queryKey ['collection-health']). 중복 요청이 합쳐져 카드마다 요청이 늘지 않는다.
  const { data: health } = useCollectionHealth()
  const emptyKind = deriveCollectionEmptyKind(health)

  return (
    <Card
      className={cn(
        'py-0 transition-colors',
        selected ? 'border-primary bg-muted' : 'hover:border-foreground/20',
      )}
    >
      <div className="flex items-stretch">
        {/* 선택 버튼 — 카드 본문 전체. 누르면 아래에 이 물품의 이벤트 영향이 뜬다. */}
        <button
          type="button"
          aria-pressed={selected}
          onClick={() => onSelect(item.id)}
          className="focus-visible:ring-ring flex min-w-0 flex-1 cursor-pointer flex-col items-start gap-1 rounded-l-xl px-4 py-3 text-left focus-visible:ring-2 focus-visible:outline-none sm:flex-row sm:items-center sm:justify-between sm:gap-4 sm:px-6"
        >
          {/* 식별 정보(왼쪽). 이미 로드된 품목에서 오므로 항상 보인다.
              min-w-0 + flex-1은 꾸밈이 아니라 꼭 필요하다. flex-1이 없으면 좁은 카드에서 이 상자의
              너비가 0으로 줄어든다(가격 블록이 shrink-0이라 콘텐츠 상자 약 177px 중 약 163px을
              차지한다). 그러면 아이콘과 배지가 너비 0인 상자를 넘쳐 가격 위에 겹쳐 그려진다. 지금은
              이름이 다른 것을 밀어내는 대신 말줄임된다. 375px에서 실측, 2026-07-15. */}
          <div className="flex w-full min-w-0 flex-1 items-center gap-2">
            <ItemIcon iconUrl={item.iconUrl} roleGroup={item.roleGroup} size="sm" />
            <span className="min-w-0 truncate font-medium">{itemLabel(item)}</span>
            <RoleBadge roleGroup={item.roleGroup} />
          </div>

          {/* 카드별 최신가 영역(오른쪽). 상태를 직접 나누므로 404가 화면 전체 ErrorState가 아니라
              카드 안의 빈 상태로 남는다. pending→스켈레톤, error/404→수집 상태에 따라 '최저가 수집
              중'(살아 있음) 또는 '데이터 없음'(NO_RUNS/실패), success→가격+KST. */}
          <div className="shrink-0 text-left sm:text-right">
            {status === 'pending' && <Skeleton className="h-6 w-28 sm:ml-auto" />}
            {status === 'error' && (
              <p className="text-muted-foreground text-sm">
                {emptyKind === 'collecting' ? '최저가 수집 중' : '데이터 없음'}
              </p>
            )}
            {status === 'success' && data && (
              <div className="space-y-0.5">
                <p className="flex items-center gap-1 text-base font-medium tabular-nums sm:justify-end">
                  <span className="text-muted-foreground text-xs font-normal">최저가</span>
                  <span aria-hidden="true">🪙</span>
                  {data.minPrice.toLocaleString('ko-KR')}
                </p>
                <p className="text-muted-foreground text-xs font-semibold">
                  수집 시각 {formatKst(data.collectedAt)}
                </p>
              </div>
            )}
          </div>
        </button>

        {/* 차트 링크 — 버튼의 형제(중첩 금지). 여전히 semantic <a>라 새 탭·키보드가 공짜. */}
        <Link
          to={`/timeline?item=${item.id}`}
          aria-label={`${itemLabel(item)} 가격 차트 보기`}
          className="border-border text-muted-foreground hover:bg-muted hover:text-foreground focus-visible:ring-ring flex shrink-0 items-center gap-1 rounded-r-xl border-l px-3 text-xs font-semibold transition-colors focus-visible:ring-2 focus-visible:outline-none"
        >
          <LineChart className="size-4" aria-hidden="true" />
          차트
        </Link>
      </div>
    </Card>
  )
}
