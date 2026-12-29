import { Card, CardContent, CardHeader } from '@/components/ui/card'
import {
  anchorSourceLabel,
  changeRateColorClass,
  formatChangeRate,
  formatPrice,
  insufficientReason,
} from '@/features/impact/impactFormat'
import { EventTypeBadge, ImpactStatusBadge } from '@/features/impact/ImpactStatusBadge'
import { formatKst } from '@/lib/formatKst'
import { cn } from '@/lib/utils'
import type { EventImpactItem } from '@/lib/schemas'

// EventImpactCards: md 미만용 카드 목록(D-04, `md:hidden`, 한 행 = 카드 하나). EventImpactTable과
// 같은 데이터, 같은 impactFormat / 배지 컴포넌트를 써서 표와 카드가 절대 달라지지 않는다.
// 백엔드가 준 순서(최신순/오래된순)를 그대로 그리고(재정렬 없음) ok와 insufficient_data를 섞어
// 보여준다.
// 중요한 항목(eventType 배지, 제목, 상태, occurredAt, changeRate)이 먼저 오고, 가격과 데이터 부족
// 설명·기준점 근거(D-08)는 보조 영역에 둔다. 이 코드는 30분 기준값을 참조하지 않는다. 희소/stale
// 판단은 insufficientReason이 한다.
export function EventImpactCards({ events }: { events: EventImpactItem[] }) {
  return (
    <div className="space-y-4 md:hidden">
      {events.map((event) => {
        const reason = insufficientReason(event)
        const isOk = event.status === 'ok' && event.changeRate != null
        return (
          <Card key={event.id}>
            <CardHeader>
              <div className="flex flex-wrap items-center gap-2">
                <EventTypeBadge eventType={event.eventType} />
                <span className="font-semibold">{event.title}</span>
                <div className="flex flex-col items-end gap-1">
                  <ImpactStatusBadge status={event.status} />
                  {/* 어떤 자로 잰 수치인지 — 스냅샷 카드와 섞여 같은 의미로 읽히지 않도록. */}
                  {anchorSourceLabel(event) && (
                    <span className="text-muted-foreground text-xs">{anchorSourceLabel(event)}</span>
                  )}
                </div>
              </div>
              <div className="flex items-center justify-between gap-4">
                <span className="text-muted-foreground text-sm tabular-nums">
                  {formatKst(event.occurredAt)} KST
                </span>
                {isOk ? (
                  <span
                    className={cn(
                      'text-base font-semibold tabular-nums',
                      changeRateColorClass(event.changeRate!),
                    )}
                  >
                    {formatChangeRate(event.changeRate!)}
                  </span>
                ) : (
                  <span className="text-warning text-sm font-semibold">{reason?.inlineLabel}</span>
                )}
              </div>
            </CardHeader>
            <CardContent className="flex flex-col gap-2">
              {isOk ? (
                <p className="tabular-nums">
                  이전가 {formatPrice(event.prePrice!)} → 이후가 {formatPrice(event.postPrice!)}
                </p>
              ) : (
                reason && (
                  <div className="flex flex-col gap-1">
                    <p className="text-muted-foreground text-sm">{reason.body}</p>
                    <p className="text-muted-foreground text-sm tabular-nums">
                      {`이전 기준: ${event.preAnchorAt ? formatKst(event.preAnchorAt) : '없음'} · 이후 기준: ${event.postAnchorAt ? formatKst(event.postAnchorAt) : '없음'}`}
                    </p>
                  </div>
                )
              )}
            </CardContent>
          </Card>
        )
      })}
    </div>
  )
}
