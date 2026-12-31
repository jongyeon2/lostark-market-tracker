import { ChevronRight } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'

import { AsyncBoundary } from '@/components/state/AsyncBoundary'
import { koreanDate } from '@/lib/dateText'
import { formatKstShort, toEpochMs } from '@/lib/formatKst'
import { useAdminCoupons, useCollectionRuns, useDailyVisits, useMissingPrices } from '@/lib/queries'
import type { Coupon, MissingPrices } from '@/lib/schemas'

import { dayAndTime, LOAD_ERROR, minutesAgo } from './adminText'
import { collectionNow, type CollectionNow } from './collectionStatus'
import { isUsable } from './couponState'
import { isError, MissingPricesCard } from './MissingPricesCard'
import { RunHistoryCard } from './RunHistoryCard'
import { StateIcon, type State } from './StateIcon'
import { visitorDays, type VisitorDay } from './visitorDays'
import { VisitorsCard } from './VisitorsCard'

const NOW_ICONS: Record<CollectionNow['state'], State> = { ok: 'ok', partial: 'warn', failed: 'error', stopped: 'error' }
const NOW_LABELS: Record<CollectionNow['state'], string> = {
  ok: '정상',
  partial: '일부 실패',
  failed: '전부 실패',
  stopped: '멈춤',
}

/** 관리자 화면의 첫 화면. 맨 위 한 줄로 "지금 문제가 있는가"에 답하고, 아래로 갈수록 자세한 내용이 나온다. */
export function StatusPage() {
  const runs = useCollectionRuns()
  const missing = useMissingPrices()
  const visits = useDailyVisits()
  const coupons = useAdminCoupons()
  const queries = [runs, missing, visits, coupons]

  // 하나라도 받지 못했으면 "문제없어요"라고 말할 수 없으므로 함께 기다리고 함께 실패한다.
  const status = queries.some((query) => query.status === 'error')
    ? 'error'
    : queries.some((query) => query.status === 'pending')
      ? 'pending'
      : 'success'
  // 받은 내용이 그대로여도 받은 시각은 바뀌므로, 이 값을 "지금"으로 쓰면 1분마다 화면을 다시 그린다. Date.now()를 쓰면
  // 수집이 멈춰 내용이 그대로일 때 화면도 멈춰서, 멈췄다는 것을 알려 주지 못한다.
  const now = runs.dataUpdatedAt
  const retry = () => queries.filter((query) => query.isError).forEach((query) => void query.refetch())

  return (
    <AsyncBoundary status={status} onRetry={retry} errorMessage={LOAD_ERROR}>
      {runs.data && missing.data && visits.data && coupons.data && (
        <StatusContent
          collection={collectionNow(runs.data, now)}
          missing={missing.data}
          days={visitorDays(visits.data, now)}
          coupons={coupons.data}
          history={<RunHistoryCard runs={runs.data} now={now} />}
        />
      )}
    </AsyncBoundary>
  )
}

function StatusContent({
  collection,
  missing,
  days,
  coupons,
  history,
}: {
  collection: CollectionNow
  missing: MissingPrices
  days: VisitorDay[]
  coupons: Coupon[]
  history: ReactNode
}) {
  const { state, last } = collection
  const [title, detail] = headline(collection, missing)
  const errors = missing.items.filter(isError).length
  const [yesterday, today] = days.slice(-2)
  const usable = coupons.filter(isUsable)
  const firstToEnd = usable.map((coupon) => coupon.expiresAt).sort()[0]

  return (
    <div className="space-y-5 md:space-y-6">
      <div className="flex items-center gap-4">
        <StateIcon state={NOW_ICONS[state]} className="size-10" />
        <div>
          <h1 className="text-2xl font-bold">{title}</h1>
          <p className="text-muted-foreground">{detail}</p>
        </div>
      </div>

      <div className="grid grid-cols-2 gap-3 md:gap-4 lg:grid-cols-4">
        <SummaryCard label="시세 수집" sub={last === undefined ? '최근 24시간 기록 없음' : lastRunText(last)}>
          <StateIcon state={NOW_ICONS[state]} className="size-6" />
          {NOW_LABELS[state]}
        </SummaryCard>
        <SummaryCard label="시세 없는 품목" sub={`매물 없음 ${missing.items.length - errors}, 오류 ${errors}`}>
          {missing.items.length}개
        </SummaryCard>
        <SummaryCard
          label="오늘 방문자"
          sub={yesterday.visitors === null ? '어제 기록 없음' : `어제 ${yesterday.visitors.toLocaleString()}명`}
        >
          {(today.visitors ?? 0).toLocaleString()}명
        </SummaryCard>
        <Link
          to="/admin/coupons"
          className="hover:bg-accent focus-visible:ring-ring relative rounded-2xl transition-colors focus-visible:ring-2 focus-visible:outline-none"
        >
          <SummaryCard
            label="쓸 수 있는 쿠폰"
            sub={firstToEnd === undefined ? '쓸 수 있는 쿠폰이 없어요' : `가장 먼저 끝나는 날 ${koreanDate(firstToEnd)}`}
          >
            {usable.length}개
          </SummaryCard>
          <ChevronRight aria-hidden className="text-muted-foreground absolute top-1/2 right-4 size-5 -translate-y-1/2" />
        </Link>
      </div>

      {history}

      <div className="grid items-start gap-5 md:gap-6 xl:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <MissingPricesCard missing={missing} />
        <VisitorsCard days={days} />
      </div>
    </div>
  )
}

function SummaryCard({ label, sub, children }: { label: string; sub: string; children: ReactNode }) {
  return (
    <div className="h-full rounded-2xl border p-4 md:p-5">
      <p className="text-muted-foreground text-sm font-medium">{label}</p>
      <p className="mt-1 flex items-center gap-2 text-2xl font-bold tabular-nums">{children}</p>
      <p className="text-muted-foreground mt-0.5 text-sm">{sub}</p>
    </div>
  )
}

function lastRunText(run: NonNullable<CollectionNow['last']>): string {
  const attempted = run.succeeded + run.noListing + run.failed
  return `${minutesAgo(toEpochMs(run.startedAt))}, ${attempted}개 중 ${run.succeeded}개 성공`
}

/** 맨 위 제목과 설명. */
function headline({ state, last, failingSince }: CollectionNow, missing: MissingPrices): [string, string] {
  if (state === 'stopped' || last === undefined) {
    return [
      '시세 수집이 멈췄어요',
      last === undefined
        ? '최근 24시간 동안 수집한 기록이 없어요.'
        : `마지막 수집은 ${formatKstShort(last.startedAt)}이에요. 10분마다 수집해야 정상이에요.`,
    ]
  }
  if (state === 'ok') {
    const title = '지금은 문제없어요'
    // 품목별 결과는 수집이 끝난 조금 뒤에 저장된다. 그 사이에 받으면 앞 수집의 오류가 아직 목록에 남아 있다.
    if (missing.items.some(isError)) return [title, '가장 최근 수집에서는 실패한 품목이 없어요.']
    const count = missing.items.length
    return [
      title,
      count === 0
        ? '모든 품목의 시세가 들어오고 있어요.'
        : `시세가 안 들어오는 ${count}개는 고장이 아니라 거래소에 매물이 없는 품목이에요.`,
    ]
  }
  const since =
    failingSince === null ? '24시간 넘게 실패하고 있어요. ' : `${dayAndTime(failingSince)} 수집부터 실패하고 있어요. `
  const cause = CAUSES[last.reason ?? ''] ?? ''
  return state === 'failed'
    ? ['시세를 하나도 못 가져왔어요', since + cause]
    : [`품목 ${last.failed}개의 시세를 못 가져왔어요`, since + (cause || '나머지 품목은 정상이에요.')]
}

/** 서버가 남긴 실패 원인. */
const CAUSES: Record<string, string> = {
  AUTH_ERROR: '로스트아크 API 키를 확인해 주세요.',
  RATE_LIMITED: 'API 호출 횟수를 넘겼어요. 다음 수집에서 다시 받아요.',
}
