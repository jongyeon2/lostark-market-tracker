import { useLatestPrice } from '@/lib/queries'
import { Card, CardContent } from '@/components/ui/card'
import { AsyncBoundary } from '@/components/state/AsyncBoundary'
import { ItemIcon } from '@/features/_shared/ItemIcon'
import { RoleBadge } from '@/features/_shared/RoleBadge'
import type { RoleGroup } from '@/features/_shared/roleGroup'
import { formatKst } from '@/lib/formatKst'

// 타임라인 전용의 가벼운 최신가 카드(D-07. 대시보드 ItemCard와는 다르다. 그쪽은 그리드에 맞춘 다른
// 모양의 카드다). 자체 useLatestPrice + 자체 <AsyncBoundary>로 동작하므로(Phase-7 D-08 / Phase-8
// D-07 격리) 최신가 조회가 실패해도 차트를 가리지 않고, 그 반대도 마찬가지다. 읽기 전용이라 폴링도
// 쓰기 기능도 없다.
//
// 가로 한 줄 레이아웃(quick 260630-gct): 식별 정보 [아이콘 · 이름 · 배지] → 골드 → 시간이 하나의
// flex 행이다. 성공 시 children은 래퍼 없는 fragment이고 AsyncBoundary도 `<>{children}</>`를
// 반환하므로, 골드/시간이 식별 정보 블록과 나란한 직계 flex 자식이 된다. 그래서 모든 간격이
// 같다(gap-6으로 균일). 휴대폰처럼 좁으면 다음 줄로 넘긴다. w-fit은 카드를 내용 크기에 맞춘다(CardContent에는 @container가 없어 고유
// 너비가 그대로 전달된다. 예전 CardHeader의 @container와 다른 점이다).
export function LatestPriceCard({
  itemId,
  displayName,
  iconUrl,
  roleGroup,
}: {
  itemId: number
  displayName: string
  // 기존 호출부가 컴파일되도록 선택 값으로 둔다. undefined는 null로 취급한다(아이콘 없음 → 대체
  // 글리프).
  iconUrl?: string | null
  roleGroup?: RoleGroup | null
}) {
  const { status, data, refetch } = useLatestPrice(itemId)

  return (
    <Card className="w-fit max-w-full">
      <CardContent className="flex flex-wrap items-center gap-x-6 gap-y-2">
        {/* 식별 정보(아이콘/이름/역할 배지)는 가격 영역의 상태와 관계없이 항상 보인다. 선택된
            품목의 부가 정보는 이미 로드된 채로 전달받는다(ICON-04·D-04). */}
        <div className="flex items-center gap-2">
          <ItemIcon iconUrl={iconUrl ?? null} roleGroup={roleGroup ?? null} size="md" />
          <span className="text-base font-semibold break-keep">{displayName}</span>
          <RoleBadge roleGroup={roleGroup ?? null} />
        </div>
        {/* 골드 · 시간: fragment의 자식이 직계 flex 형제가 되므로, 둘 사이의 간격이 식별 정보↔가격
            간격과 같다(행 전체가 gap-6으로 균일). */}
        <AsyncBoundary status={status} onRetry={() => refetch()}>
          {data && (
            <>
              <p className="text-xl font-semibold tabular-nums whitespace-nowrap">
                {data.minPrice.toLocaleString('ko-KR')} G
              </p>
              <p className="text-muted-foreground text-sm font-semibold whitespace-nowrap">
                {formatKst(data.collectedAt)} KST
              </p>
            </>
          )}
        </AsyncBoundary>
      </CardContent>
    </Card>
  )
}
