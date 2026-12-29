import { useState } from 'react'

import { AsyncBoundary } from '@/components/state/AsyncBoundary'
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
import { useAdminCoupons, useCreateCoupon, useDeleteCoupon, useReplaceCoupon } from '@/lib/queries'
import type { AdminCouponRequest, Coupon } from '@/lib/schemas'

/*
  쿠폰 CRUD 구역(COUPON-01). EventSection과 같은 구성이다. 위쪽 인라인 폼(대화상자 없음)에서
  생성(POST 201)과 수정(PUT 전체 교체, 200)을 하고, 아래 목록(expires_at 오름차순, 먼저 만료되는
  것부터)에서 수정과 삭제를 한다. 삭제는 인라인 2단계 확인을 거친다. EventSection과 달리 기간은
  날짜만 받는 <Input type="date"> 한 쌍이고, "YYYY-MM-DD" 값을 그대로 보낸다. KST↔UTC 변환이
  없다(D-01, kstLocalToUtcIso를 일부러 쓰지 않는다). 시작일은 선택 값이다(V8). 비워 두면 null로
  보내고, 대시보드는 없는 시작일을 지어내는 대신 "~ 만료일"로 보여준다. PUT은 전체 교체이므로
  수정하면서 이 칸을 비우면 실제로 지워진다. 모든 변경은 ['admin-coupons']와 ['coupons']를 함께
  무효화해 대시보드 패널도 갱신된다. 401이면 전역 자동 로그아웃이 실행된다(D-03).
*/

const MUTATION_FAIL = '요청을 처리하지 못했어요. 잠시 후 다시 시도해 주세요.'
const CONNECTION_ERROR =
  '백엔드에 연결하지 못했어요. admin 백엔드(:8080)가 켜져 있는지 확인하고 다시 시도하세요.'

type Feedback = { kind: 'success' | 'error'; text: string }

// 날짜만 있는 "YYYY-MM-DD"(D-01) → 표시용 "YYYY.MM.DD". formatKst를 쓰지 않는다(여기에는 UTC 시점이
// 없다).
function formatExpiry(expiresAt: string): string {
  return expiresAt.slice(0, 10).replace(/-/g, '.')
}

export function CouponSection() {
  const couponsQuery = useAdminCoupons()
  const createCoupon = useCreateCoupon()
  const replaceCoupon = useReplaceCoupon()
  const deleteCoupon = useDeleteCoupon()

  const [code, setCode] = useState('')
  const [reward, setReward] = useState('')
  const [startsAt, setStartsAt] = useState('')
  const [expiresAt, setExpiresAt] = useState('')
  const [editingId, setEditingId] = useState<number | null>(null)
  const [confirmingDeleteId, setConfirmingDeleteId] = useState<number | null>(null)
  const [feedback, setFeedback] = useState<Feedback | null>(null)

  const isEditing = editingId !== null
  const isSubmitting = createCoupon.isPending || replaceCoupon.isPending

  function resetForm() {
    setCode('')
    setReward('')
    setStartsAt('')
    setExpiresAt('')
    setEditingId(null)
  }

  function submit() {
    const body: AdminCouponRequest = {
      code: code.trim(),
      reward: reward.trim(),
      // "YYYY-MM-DD"를 그대로 보낸다. KST 변환 없음(D-01). 시작일이 비어 있으면 ""이 아니라
      // null이다(백엔드는 LocalDate를 받는다. 빈 문자열은 날짜가 아니고, null이 "미상"을 뜻한다).
      startsAt: startsAt || null,
      expiresAt,
    }
    const onSuccess = (text: string) => () => {
      setFeedback({ kind: 'success', text })
      resetForm()
    }
    const onError = () => setFeedback({ kind: 'error', text: MUTATION_FAIL })

    if (editingId !== null) {
      replaceCoupon.mutate({ id: editingId, body }, { onSuccess: onSuccess('변경을 저장했어요.'), onError })
    } else {
      createCoupon.mutate(body, { onSuccess: onSuccess('쿠폰을 등록했어요.'), onError })
    }
  }

  function startEdit(coupon: Coupon) {
    setEditingId(coupon.id)
    setCode(coupon.code)
    setReward(coupon.reward)
    // <input type="date">에 미리 채울 날짜 값. 시작일이 null이면 칸을 비워 둔다.
    setStartsAt(coupon.startsAt?.slice(0, 10) ?? '')
    setExpiresAt(coupon.expiresAt.slice(0, 10))
    setConfirmingDeleteId(null)
    setFeedback(null)
  }

  function confirmDelete(id: number) {
    deleteCoupon.mutate(id, {
      onSuccess: () => {
        setFeedback({ kind: 'success', text: '쿠폰을 삭제했어요.' })
        setConfirmingDeleteId(null)
        if (editingId === id) resetForm()
      },
      onError: () => setFeedback({ kind: 'error', text: MUTATION_FAIL }),
    })
  }

  // expiresAt은 "YYYY-MM-DD" 문자열이라 사전순 오름차순 정렬이 곧 시간순이다(먼저 만료되는 것부터).
  const coupons = couponsQuery.data
    ? [...couponsQuery.data].sort((a, b) => a.expiresAt.localeCompare(b.expiresAt))
    : []

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-xl">쿠폰</CardTitle>
      </CardHeader>
      <CardContent className="space-y-6">
        {/* 인라인 생성/수정 폼. 입력란은 세로로 쌓고, 라벨↔입력 sm/8px, 입력란 사이 md/16px. */}
        <form
          className="space-y-4"
          onSubmit={(event) => {
            event.preventDefault()
            if (isSubmitting) return
            submit()
          }}
        >
          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="coupon-code">
              코드
            </label>
            <Input
              id="coupon-code"
              value={code}
              onChange={(event) => setCode(event.target.value)}
              required
            />
          </div>

          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="coupon-reward">
              보상
            </label>
            <Input
              id="coupon-reward"
              value={reward}
              onChange={(event) => setReward(event.target.value)}
              required
            />
          </div>

          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="coupon-starts-at">
              시작일 <span className="text-muted-foreground font-normal">(선택)</span>
            </label>
            <Input
              id="coupon-starts-at"
              type="date"
              value={startsAt}
              max={expiresAt || undefined}
              onChange={(event) => setStartsAt(event.target.value)}
            />
          </div>

          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="coupon-expires-at">
              만료일
            </label>
            <Input
              id="coupon-expires-at"
              type="date"
              value={expiresAt}
              onChange={(event) => setExpiresAt(event.target.value)}
              required
            />
          </div>

          <div className="flex items-center gap-2">
            <Button
              type="submit"
              disabled={
                isSubmitting || code.trim() === '' || reward.trim() === '' || expiresAt === ''
              }
            >
              {isEditing
                ? isSubmitting
                  ? '저장 중…'
                  : '변경 저장'
                : isSubmitting
                  ? '등록 중…'
                  : '쿠폰 등록'}
            </Button>
            {isEditing && (
              <Button type="button" variant="outline" onClick={resetForm} disabled={isSubmitting}>
                취소
              </Button>
            )}
          </div>
        </form>

        {feedback && (
          <p className={feedback.kind === 'error' ? 'text-destructive text-base' : 'text-base'}>
            {feedback.text}
          </p>
        )}

        {/* 쿠폰 목록: expires_at 오름차순(먼저 만료되는 것부터). 로딩/빈 상태/오류는
            AsyncBoundary가 맡는다. */}
        <AsyncBoundary
          status={couponsQuery.status}
          isEmpty={coupons.length === 0}
          onRetry={() => couponsQuery.refetch()}
          emptyHeading="등록된 쿠폰이 없어요"
          emptyBody="위 폼에서 첫 쿠폰을 등록하면 목록에 표시됩니다."
          errorMessage={CONNECTION_ERROR}
        >
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>코드</TableHead>
                <TableHead>보상</TableHead>
                <TableHead>만료일</TableHead>
                <TableHead className="text-right">관리</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {coupons.map((coupon) => (
                <TableRow key={coupon.id}>
                  <TableCell className="font-semibold">{coupon.code}</TableCell>
                  <TableCell className="whitespace-normal">{coupon.reward}</TableCell>
                  <TableCell className="tabular-nums">{formatExpiry(coupon.expiresAt)}</TableCell>
                  <TableCell className="text-right">
                    {confirmingDeleteId === coupon.id ? (
                      // 인라인 2단계 삭제 확인. 행의 버튼 자리를 그대로 대신한다.
                      <div className="flex flex-wrap items-center justify-end gap-2">
                        <span className="text-muted-foreground text-sm">
                          이 쿠폰을 삭제할까요? 되돌릴 수 없습니다.
                        </span>
                        <Button
                          size="sm"
                          variant="destructive"
                          onClick={() => confirmDelete(coupon.id)}
                          disabled={deleteCoupon.isPending}
                        >
                          삭제
                        </Button>
                        <Button
                          size="sm"
                          variant="outline"
                          onClick={() => setConfirmingDeleteId(null)}
                          disabled={deleteCoupon.isPending}
                        >
                          취소
                        </Button>
                      </div>
                    ) : (
                      <div className="flex items-center justify-end gap-2">
                        <Button size="sm" variant="outline" onClick={() => startEdit(coupon)}>
                          수정
                        </Button>
                        <Button
                          size="sm"
                          variant="destructive"
                          onClick={() => {
                            setConfirmingDeleteId(coupon.id)
                            setFeedback(null)
                          }}
                        >
                          삭제
                        </Button>
                      </div>
                    )}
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
