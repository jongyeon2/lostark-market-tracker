import { useRef, useState } from 'react'

import { AsyncBoundary } from '@/components/state/AsyncBoundary'
import { Button } from '@/components/ui/button'
import { useAdminCoupons, useCreateCoupon, useDeleteCoupon, useReplaceCoupon } from '@/lib/queries'
import type { Coupon } from '@/lib/schemas'
import { cn } from '@/lib/utils'

import { dottedDate, LOAD_ERROR, SAVE_ERROR } from './adminText'
import { findCoupons, type NoticeCoupon } from './couponNotice'
import { couponState, isEnded, sortCoupons } from './couponState'
import { DeleteButton, ROW_ACTION } from './DeleteButton'
import { Field, FIELD } from './Field'
import { StateIcon } from './StateIcon'
import { StatusMessage, type Message } from './StatusMessage'

/** 입력 칸의 내용. id가 있으면 그 쿠폰을 고치는 중이다. 날짜는 한국 날짜 "YYYY-MM-DD"를 그대로 보낸다. */
type Draft = { id: number | null; code: string; reward: string; startsAt: string; expiresAt: string }

const EMPTY: Draft = { id: null, code: '', reward: '', startsAt: '', expiresAt: '' }

const COLUMNS = 'lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)_14rem_8rem_14rem]'

/** 쿠폰 등록과 목록. 공지를 붙여 넣으면 코드와 기간을 채워 준다. */
export function CouponPage() {
  const query = useAdminCoupons()
  const create = useCreateCoupon()
  const replace = useReplaceCoupon()
  const remove = useDeleteCoupon()

  const [notice, setNotice] = useState('')
  const [draft, setDraft] = useState(EMPTY)
  const [message, setMessage] = useState<Message | null>(null)
  const formRef = useRef<HTMLFormElement>(null)

  const coupons = sortCoupons(query.data ?? [])
  const found = findCoupons(notice)
  const saving = create.isPending || replace.isPending
  const reversed = draft.startsAt !== '' && draft.expiresAt !== '' && draft.startsAt > draft.expiresAt
  const canSave = draft.code.trim() !== '' && draft.reward.trim() !== '' && draft.expiresAt !== '' && !reversed

  const change = (changes: Partial<Draft>) => setDraft((before) => ({ ...before, ...changes }))

  function changeNotice(text: string) {
    setNotice(text)
    const next = findCoupons(text)
    // 글자만 조금 고쳤고 찾은 쿠폰은 그대로면, 이미 적은 보상이 지워지지 않게 다시 채우지 않는다.
    const same = JSON.stringify(next) === JSON.stringify(found)
    if (same && (next.length > 1 || next[0]?.code === draft.code)) return
    if (text.trim() === '') setMessage(null)
    else if (next.length === 0) {
      setMessage({ icon: 'warn', text: '쿠폰 코드를 찾지 못했어요. 입력 칸에 직접 적어 주세요.' })
    } else if (next.length === 1) fill(next[0])
    else setMessage({ icon: 'ok', text: `쿠폰 ${next.length}개를 찾았어요. 하나씩 골라 주세요.` })
  }

  /** 찾은 쿠폰으로 입력 칸을 채운다. 이미 등록한 코드면 새로 만들지 않고 그 쿠폰의 기간을 고친다. */
  function fill(coupon: NoticeCoupon) {
    const registered = coupons.find(({ code }) => code === coupon.code)
    if (registered !== undefined) {
      setDraft({
        ...draftOf(registered),
        startsAt: coupon.startsAt || (registered.startsAt ?? ''),
        expiresAt: coupon.expiresAt || registered.expiresAt,
      })
      setMessage({
        icon: 'ok',
        text:
          coupon.expiresAt === ''
            ? '이미 등록한 쿠폰이에요. 바꿀 것이 있으면 고치고 저장해 주세요.'
            : '이미 등록한 쿠폰이라 기간만 새로 채웠어요. 확인하고 저장해 주세요.',
      })
      return
    }
    setDraft({ ...EMPTY, ...coupon })
    setMessage(
      coupon.expiresAt === ''
        ? { icon: 'warn', text: '코드만 찾았어요. 보상과 기간을 적어 주세요.' }
        : { icon: 'ok', text: '코드와 기간을 채웠어요. 보상만 적으면 돼요.' },
    )
  }

  function startEdit(coupon: Coupon) {
    setDraft(draftOf(coupon))
    setMessage(null)
    formRef.current?.focus({ preventScroll: true })
    formRef.current?.scrollIntoView({ block: 'center', behavior: 'smooth' })
  }

  function save() {
    const body = {
      code: draft.code.trim(),
      reward: draft.reward.trim(),
      startsAt: draft.startsAt || null,
      expiresAt: draft.expiresAt,
    }
    const done = (text: string) => ({
      onSuccess: () => {
        setDraft(EMPTY)
        setMessage({ icon: 'ok', text })
      },
      onError: () => setMessage({ icon: 'error', text: SAVE_ERROR }),
    })
    if (draft.id === null) create.mutate(body, done(`'${body.code}' 쿠폰을 등록했어요.`))
    else replace.mutate({ id: draft.id, body }, done(`'${body.code}' 쿠폰을 고쳤어요.`))
  }

  function deleteCoupon(coupon: Coupon) {
    remove.mutate(coupon.id, {
      onSuccess: () => {
        if (draft.id === coupon.id) setDraft(EMPTY)
        setMessage({ icon: 'ok', text: `'${coupon.code}' 쿠폰을 지웠어요.` })
      },
      onError: () => setMessage({ icon: 'error', text: '지우지 못했어요. 잠시 후 다시 시도해 주세요.' }),
    })
  }

  return (
    <div className="space-y-5 md:space-y-6">
      <h1 className="text-2xl font-bold">쿠폰</h1>

      <section className="grid gap-x-8 gap-y-6 rounded-2xl border p-5 md:p-6 lg:grid-cols-2">
        <div>
          <label htmlFor="coupon-notice" className="text-lg font-bold">
            공지 붙여넣기
          </label>
          <p id="coupon-notice-help" className="text-muted-foreground mb-3 text-sm">
            공식 쿠폰 안내 글을 붙여 넣으면 코드와 기간을 채워 드려요. 코드만 넣어도 돼요
          </p>
          <textarea
            id="coupon-notice"
            aria-describedby="coupon-notice-help"
            value={notice}
            onChange={(event) => changeNotice(event.target.value)}
            placeholder="여기에 붙여 넣기"
            className="border-primary bg-selected placeholder:text-muted-foreground focus-visible:ring-ring/50 h-40 w-full resize-y rounded-xl border-2 px-4 py-3 outline-none focus-visible:ring-[3px]"
          />
          {found.length > 1 && (
            <ul className="mt-2 flex flex-wrap gap-2">
              {found.map((coupon) => (
                <li key={coupon.code}>
                  <button
                    type="button"
                    aria-pressed={draft.code === coupon.code}
                    onClick={() => fill(coupon)}
                    className={cn(
                      'focus-visible:ring-ring h-11 rounded-xl border px-4 font-semibold focus-visible:ring-2 focus-visible:outline-none',
                      draft.code === coupon.code ? 'border-primary bg-selected text-primary' : 'hover:bg-accent',
                    )}
                  >
                    {coupon.code}
                    {coupons.some(({ code }) => code === coupon.code) && (
                      <span className="text-muted-foreground font-normal"> 등록됨</span>
                    )}
                  </button>
                </li>
              ))}
            </ul>
          )}
          <div className="mt-3">
            <StatusMessage message={message} />
          </div>
        </div>

        <form
          ref={formRef}
          tabIndex={-1}
          aria-label="쿠폰 입력"
          className="space-y-4 outline-none"
          onSubmit={(event) => {
            event.preventDefault()
            if (canSave && !saving) save()
          }}
        >
          <Field label="코드">
            <input
              className={FIELD}
              value={draft.code}
              maxLength={100}
              onChange={(event) => change({ code: event.target.value })}
            />
          </Field>
          <Field label="보상">
            <input
              className={FIELD}
              value={draft.reward}
              maxLength={300}
              placeholder="예: 8주년선물"
              onChange={(event) => change({ reward: event.target.value })}
            />
          </Field>
          <div className="grid grid-cols-2 gap-3">
            <Field label="시작일" optional>
              <input
                type="date"
                className={FIELD}
                value={draft.startsAt}
                onChange={(event) => change({ startsAt: event.target.value })}
              />
            </Field>
            <Field label="만료일">
              <input
                type="date"
                className={FIELD}
                value={draft.expiresAt}
                onChange={(event) => change({ expiresAt: event.target.value })}
              />
            </Field>
          </div>
          {reversed && <p className="text-destructive text-sm">시작일이 만료일보다 늦어요.</p>}
          <div className="flex gap-2">
            <Button type="submit" disabled={!canSave || saving} className="h-11 flex-1 rounded-xl text-base">
              {saving ? '저장 중…' : draft.id === null ? '쿠폰 등록' : '변경 저장'}
            </Button>
            {draft.id !== null && (
              <Button
                type="button"
                variant="outline"
                disabled={saving}
                onClick={() => {
                  setDraft(EMPTY)
                  setMessage(null)
                }}
                className="h-11 rounded-xl px-5 text-base"
              >
                취소
              </Button>
            )}
          </div>
        </form>
      </section>

      <AsyncBoundary
        status={query.status}
        isEmpty={coupons.length === 0}
        onRetry={() => void query.refetch()}
        emptyHeading="등록한 쿠폰이 없어요"
        emptyBody="위에서 쿠폰을 등록하면 홈 화면에 나와요."
        errorMessage={LOAD_ERROR}
      >
        <section className="overflow-hidden rounded-2xl border">
          <h2 className="px-5 pt-5 pb-3 text-lg font-bold md:px-6 md:pt-6">
            쿠폰 목록 <span className="text-muted-foreground font-normal">{coupons.length}개</span>
          </h2>
          <div className={cn('text-muted-foreground hidden gap-4 px-6 pb-2 text-sm lg:grid', COLUMNS)}>
            <span>코드</span>
            <span>보상</span>
            <span>기간</span>
            <span>상태</span>
          </div>
          <ul>
            {coupons.map((coupon) => (
              <li
                key={coupon.id}
                className={cn(
                  'grid grid-cols-[1fr_auto] items-center gap-x-4 gap-y-1 border-t px-5 py-3 md:px-6',
                  COLUMNS,
                  isEnded(coupon) && 'bg-muted text-muted-foreground',
                  draft.id === coupon.id && 'bg-selected',
                )}
              >
                <span className="col-span-2 font-semibold break-all lg:col-span-1">{coupon.code}</span>
                <span className="col-span-2 lg:col-span-1">{coupon.reward}</span>
                <span className="col-span-2 tabular-nums lg:col-span-1">
                  {coupon.startsAt === null ? '' : `${dottedDate(coupon.startsAt)} `}~ {dottedDate(coupon.expiresAt)}
                </span>
                <CouponStateLabel coupon={coupon} />
                <span className="-mr-2.5 flex flex-wrap items-center justify-end gap-1">
                  <button
                    type="button"
                    aria-label={`${coupon.code} 수정`}
                    onClick={() => startEdit(coupon)}
                    className={ROW_ACTION}
                  >
                    수정
                  </button>
                  <DeleteButton
                    name={coupon.code}
                    onDelete={() => deleteCoupon(coupon)}
                    disabled={remove.isPending}
                  />
                </span>
              </li>
            ))}
          </ul>
        </section>
      </AsyncBoundary>
    </div>
  )
}

function draftOf(coupon: Coupon): Draft {
  const { id, code, reward, startsAt, expiresAt } = coupon
  return { id, code, reward, startsAt: startsAt ?? '', expiresAt }
}

function CouponStateLabel({ coupon }: { coupon: Coupon }) {
  const { icon, label } = couponState(coupon)
  return (
    <span className="flex items-center gap-2 font-medium whitespace-nowrap">
      <StateIcon state={icon} />
      {label}
    </span>
  )
}
