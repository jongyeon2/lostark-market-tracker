import { useState } from 'react'

import { AsyncBoundary } from '@/components/state/AsyncBoundary'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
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
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/utils'
import { useAddItem, useAdminItems, useDeactivateItem, useReactivateItem } from '@/lib/queries'
import type { AdminItemRequest, TrackedItem } from '@/lib/schemas'
import { itemLabel } from '@/features/_shared/itemLabel'

/*
  워치리스트 CRUD 구역(ADMINUI-04). 15-01의 GET /api/admin/items(활성+비활성, D-13)를 쓰므로, 활성
  품목만 주는 공개 GET으로는 볼 수 없는 비활성 품목도 관리자가 본다(D-12). 인라인 추가 폼(D-07)이
  POST로 생성한다(201). 각 행은 활성(up/초록) / 비활성(neutral/slate) 배지(StatusBadge 선례)를
  보여준다. 비활성 버튼(destructive)은 인라인 2단계 확인을 거치고(D-09, 소프트 삭제 204), 재활성
  버튼(강조색)은 externalItemId를 다시 POST한다(200, D-13). 모든 변경은 ['admin-items']를 무효화해
  다시 조회하고(D-10) 결과를 인라인으로 알린다. 추가할 때 409면 중복 전용 경고를 보여주고, 401이면
  15-02의 전역 자동 로그아웃이 실행된다(D-03).
*/
const MUTATION_FAIL = '요청을 처리하지 못했어요. 잠시 후 다시 시도해 주세요.'
const DUPLICATE_WARNING = '이미 활성 상태인 품목이에요.'
const CONNECTION_ERROR =
  '백엔드에 연결하지 못했어요. admin 백엔드(:8080)가 켜져 있는지 확인하고 다시 시도하세요.'

type Feedback = { kind: 'success' | 'warning' | 'error'; text: string }

function ActiveBadge({ active }: { active: boolean }) {
  // StatusBadge/ImpactStatusBadge의 색 배지 선례를 따른다(강조색이 아니라 의미색 bg/10 + 글자색).
  return active ? (
    <Badge variant="secondary" className="bg-up/10 text-up text-sm font-semibold">
      활성
    </Badge>
  ) : (
    <Badge variant="secondary" className="bg-neutral/10 text-neutral text-sm font-semibold">
      비활성
    </Badge>
  )
}

export function WatchlistSection() {
  const itemsQuery = useAdminItems()
  const addItem = useAddItem()
  const deactivateItem = useDeactivateItem()
  const reactivateItem = useReactivateItem()

  const [externalItemId, setExternalItemId] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [category, setCategory] = useState('')
  const [confirmingDeactivateId, setConfirmingDeactivateId] = useState<number | null>(null)
  const [feedback, setFeedback] = useState<Feedback | null>(null)

  function submitAdd() {
    const body: AdminItemRequest = {
      externalItemId: externalItemId.trim(),
      displayName: displayName.trim(),
      category: category.trim() ? category.trim() : undefined,
    }
    addItem.mutate(body, {
      onSuccess: () => {
        setFeedback({ kind: 'success', text: '품목을 추가했어요.' })
        setExternalItemId('')
        setDisplayName('')
        setCategory('')
      },
      onError: (error) => {
        // 409는 그 품목이 이미 있고 활성이라는 뜻이다. 무엇을 해야 할지 알 수 있는 전용 경고를
        // 보여준다(D-13/ADMINUI-04).
        if (error instanceof ApiError && error.status === 409) {
          setFeedback({ kind: 'warning', text: DUPLICATE_WARNING })
        } else {
          setFeedback({ kind: 'error', text: MUTATION_FAIL })
        }
      },
    })
  }

  function confirmDeactivate(id: number) {
    deactivateItem.mutate(id, {
      onSuccess: () => {
        setFeedback({ kind: 'success', text: '품목을 비활성했어요.' })
        setConfirmingDeactivateId(null)
      },
      onError: () => setFeedback({ kind: 'error', text: MUTATION_FAIL }),
    })
  }

  function reactivate(item: TrackedItem) {
    reactivateItem.mutate(item, {
      onSuccess: () => setFeedback({ kind: 'success', text: '품목을 재활성했어요.' }),
      onError: () => setFeedback({ kind: 'error', text: MUTATION_FAIL }),
    })
  }

  // 15-01이 정해진 순서(활성 먼저, displayName 오름차순)로 반환하므로 그대로 그린다.
  const items = itemsQuery.data ?? []
  const feedbackClass =
    feedback?.kind === 'error'
      ? 'text-destructive'
      : feedback?.kind === 'warning'
        ? 'text-warning'
        : undefined

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-xl">워치리스트</CardTitle>
      </CardHeader>
      <CardContent className="space-y-6">
        {/* 인라인 추가 폼(D-07). */}
        <form
          className="space-y-4"
          onSubmit={(event) => {
            event.preventDefault()
            if (addItem.isPending) return
            submitAdd()
          }}
        >
          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="item-external-id">
              아이템 번호
            </label>
            <Input
              id="item-external-id"
              value={externalItemId}
              onChange={(event) => setExternalItemId(event.target.value)}
              placeholder="로스트아크 아이템 번호"
              required
            />
          </div>

          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="item-display-name">
              표시 이름
            </label>
            <Input
              id="item-display-name"
              value={displayName}
              onChange={(event) => setDisplayName(event.target.value)}
              required
            />
          </div>

          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="item-category">
              분류 (선택)
            </label>
            <Input
              id="item-category"
              value={category}
              onChange={(event) => setCategory(event.target.value)}
            />
          </div>

          <Button
            type="submit"
            disabled={addItem.isPending || externalItemId.trim() === '' || displayName.trim() === ''}
          >
            {addItem.isPending ? '추가 중…' : '품목 추가'}
          </Button>
        </form>

        {feedback && <p className={cn('text-base', feedbackClass)}>{feedback.text}</p>}

        {/* 활성 + 비활성 품목 목록(GET /api/admin/items에서 받음, D-12/13). */}
        <AsyncBoundary
          status={itemsQuery.status}
          isEmpty={items.length === 0}
          onRetry={() => itemsQuery.refetch()}
          emptyHeading="워치리스트가 비어 있어요"
          emptyBody="위에서 로스트아크 아이템 번호로 품목을 추가하면 수집 대상이 됩니다."
          errorMessage={CONNECTION_ERROR}
        >
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>아이템</TableHead>
                <TableHead>번호</TableHead>
                <TableHead>상태</TableHead>
                <TableHead className="text-right">관리</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {items.map((item) => {
                const reactivating = reactivateItem.isPending && reactivateItem.variables?.id === item.id
                return (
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
                    <TableCell className="text-right">
                      {item.active ? (
                        confirmingDeactivateId === item.id ? (
                          // 인라인 2단계 비활성 확인(D-09).
                          <div className="flex flex-wrap items-center justify-end gap-2">
                            <span className="text-muted-foreground text-sm">
                              이 품목을 비활성할까요? 수집 대상에서 제외됩니다.
                            </span>
                            <Button
                              size="sm"
                              variant="destructive"
                              onClick={() => confirmDeactivate(item.id)}
                              disabled={deactivateItem.isPending}
                            >
                              비활성
                            </Button>
                            <Button
                              size="sm"
                              variant="outline"
                              onClick={() => setConfirmingDeactivateId(null)}
                              disabled={deactivateItem.isPending}
                            >
                              취소
                            </Button>
                          </div>
                        ) : (
                          <Button
                            size="sm"
                            variant="destructive"
                            onClick={() => {
                              setConfirmingDeactivateId(item.id)
                              setFeedback(null)
                            }}
                          >
                            비활성
                          </Button>
                        )
                      ) : (
                        // 재활성 = externalItemId를 다시 POST(강조색/주 버튼이며 destructive가
                        //   아니다, D-13).
                        <Button size="sm" onClick={() => reactivate(item)} disabled={reactivating}>
                          {reactivating ? '재활성 중…' : '재활성'}
                        </Button>
                      )}
                    </TableCell>
                  </TableRow>
                )
              })}
            </TableBody>
          </Table>
        </AsyncBoundary>
      </CardContent>
    </Card>
  )
}
