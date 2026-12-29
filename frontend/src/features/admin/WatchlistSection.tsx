import { AsyncBoundary } from '@/components/state/AsyncBoundary'
import { Badge } from '@/components/ui/badge'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import { ItemIcon } from '@/features/_shared/ItemIcon'
import { RoleBadge } from '@/features/_shared/RoleBadge'
import { itemLabel } from '@/features/_shared/itemLabel'
import { useAdminItems } from '@/lib/queries'

/*
  수집 품목 목록(읽기 전용). 공개 목록에는 없는 '수집 중단' 품목까지 보여준다. 품목을 더하거나 빼는 일은
  화면이 아니라 백엔드의 명단 파일(catalog/watchlist.yml)에서 하고, 배포할 때 반영된다. 품목별 수집
  결과를 보여주는 화면은 UI 개편 때 이 자리에 만든다(docs/renewal/architecture-v2.md D4).
*/
const CONNECTION_ERROR =
  '백엔드에 연결하지 못했어요. admin 백엔드(:8080)가 켜져 있는지 확인하고 다시 시도하세요.'

function ActiveBadge({ active }: { active: boolean }) {
  // StatusBadge/ImpactStatusBadge의 색 배지 선례를 따른다(강조색이 아니라 의미색 bg/10 + 글자색).
  return active ? (
    <Badge variant="secondary" className="bg-up/10 text-up text-sm font-semibold">
      수집 중
    </Badge>
  ) : (
    <Badge variant="secondary" className="bg-neutral/10 text-neutral text-sm font-semibold">
      수집 중단
    </Badge>
  )
}

export function WatchlistSection() {
  const itemsQuery = useAdminItems()
  // 백엔드가 정한 순서(수집 중 먼저, 이름순) 그대로 그린다.
  const items = itemsQuery.data ?? []

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-xl">수집 품목</CardTitle>
      </CardHeader>
      <CardContent>
        <AsyncBoundary
          status={itemsQuery.status}
          isEmpty={items.length === 0}
          onRetry={() => itemsQuery.refetch()}
          emptyHeading="수집 품목이 없어요"
          emptyBody="백엔드 worker가 기동할 때 명단 파일의 품목이 등록됩니다."
          errorMessage={CONNECTION_ERROR}
        >
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>아이템</TableHead>
                <TableHead>번호</TableHead>
                <TableHead>상태</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {items.map((item) => (
                <TableRow key={item.id}>
                  <TableCell>
                    <div className="flex items-center gap-2">
                      <ItemIcon iconUrl={item.iconUrl} roleGroup={item.roleGroup} size="sm" />
                      <span className="font-semibold whitespace-normal">{itemLabel(item)}</span>
                      <RoleBadge roleGroup={item.roleGroup} />
                    </div>
                  </TableCell>
                  <TableCell className="tabular-nums">{item.externalItemId}</TableCell>
                  <TableCell>
                    <ActiveBadge active={item.active} />
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </AsyncBoundary>
      </CardContent>
    </Card>
  )
}
