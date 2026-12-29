import { useCollectionHealth } from '@/lib/queries'
import { AsyncBoundary } from '@/components/state/AsyncBoundary'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { formatKst } from '@/lib/formatKst'
import { cn } from '@/lib/utils'
import type { CollectionHealth } from '@/lib/schemas'

import { StatusBadge } from './StatusBadge'
import { SummaryMarker } from './SummaryMarker'

/*
  HealthCard: 수집 파이프라인이 살아 있음을 보여주는 카드(DASH-01/02). 처음에는 대시보드에 있었고,
  지금은 관리자 콘솔의 CollectionSection이 쓴다. 07-02의 useCollectionHealth() 훅을 쓰고 자기
  본문을 자체 <AsyncBoundary>로 감싼다(Phase 7 D-08). 그래서 상태 조회가 실패하면 카드 안에
  ErrorState(+'다시 불러오기')가 보일 뿐 같은 화면의 다른 구역을 가리지 않는다(위젯별 격리, D-07).
  성공하면 08-01의 기본 요소(네 등급 상태의 StatusBadge, AUTH_ERROR/RATE_LIMITED의 SummaryMarker)를
  조합하고, 매핑을 다시 만들지 않는다. NO_RUNS는 성공 경로의 대기 분기다(차분한 문구이며 오류가
  아니다. 완료조건 #5). health는 빈 목록이 아니라 객체 하나이기 때문이다(그래서 AsyncBoundary의
  isEmpty를 쓰지 않는다).
  읽기 전용: 훅 하나뿐이고 폴링·쓰기 기능·백엔드 변경이 없다.
*/
export function HealthCard() {
  const { status, data, refetch } = useCollectionHealth()

  return (
    <Card>
      <AsyncBoundary status={status} onRetry={() => refetch()}>
        {data && <HealthContent health={data} />}
      </AsyncBoundary>
    </Card>
  )
}

function HealthContent({ health }: { health: CollectionHealth }) {
  const { status, summaryMessage, lastRunAt, itemsAttempted, itemsSucceeded, itemsFailed } = health
  const isNoRuns = status === 'NO_RUNS'

  return (
    <>
      {/* 왼쪽은 제목(Heading 20/600), 오른쪽은 네 등급 StatusBadge. */}
      <CardHeader className="flex flex-row items-center justify-between gap-4">
        <CardTitle className="text-xl">API 상태</CardTitle>
        <StatusBadge status={status} />
      </CardHeader>

      <CardContent className="space-y-2">
        {isNoRuns ? (
          // NO_RUNS 대기 분기. 차분한 문구이며 오류가 아니다(완료조건 #5). 공용 EmptyState와 같은
          // 글자 모양(Heading + muted Body)을 써서, 아직 실행된 적 없는 파이프라인이 대기 중으로
          // 읽힌다.
          <div className="space-y-1">
            <p className="text-xl font-semibold">아직 수집 실행 기록이 없어요</p>
            <p className="text-muted-foreground text-base">
              스케줄러가 첫 수집을 마치면 시도·성공·실패와 마지막 실행 시각이 여기 표시됩니다.
            </p>
          </div>
        ) : (
          <>
            {/* 건수는 /api/health/collection의 원래 숫자 그대로다. tabular-nums로 자릿수를 맞춘다.
                실패는 실제 실패가 있을 때만 text-down이 된다. */}
            <p className="text-sm font-semibold tabular-nums">
              시도 {itemsAttempted} · 성공 {itemsSucceeded} ·{' '}
              <span className={cn(itemsFailed > 0 && 'text-down')}>실패 {itemsFailed}</span>
            </p>
            <p className="text-muted-foreground text-sm font-semibold">
              마지막 실행 {lastRunAt ? formatKst(lastRunAt) : '—'}
            </p>
          </>
        )}

        {/* 진단 마커(AUTH_ERROR/RATE_LIMITED). summaryMessage가 null이면 아무것도 그리지 않는다. */}
        <SummaryMarker summaryMessage={summaryMessage} />
      </CardContent>
    </>
  )
}
