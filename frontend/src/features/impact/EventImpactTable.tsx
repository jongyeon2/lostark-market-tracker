import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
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

// EventImpactTable: md 이상용 결과 표(D-04, `hidden md:block`). 백엔드가 준 순서(최신순/오래된순)를
// 그대로 그리고(프론트 재정렬 없음, D-09) ok와 insufficient_data를 한 표에 섞되 배지로만 구분한다.
// 정직한 데이터의 핵심: changeRate가 null이면 0이나 빈칸으로 보여주지 않는다. 데이터가 부족한 행은
// 숫자 대신 이유(inlineLabel)를 보여주고, "왜"의 근거로 기준점 시각(D-08)을 드러낸다. 이 코드는
// 30분 기준값을 참조하지 않는다. 희소/stale 판단은 전적으로 insufficientReason이 한다.
export function EventImpactTable({ events }: { events: EventImpactItem[] }) {
  return (
    <div className="hidden md:block">
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead>이벤트</TableHead>
            <TableHead>종류</TableHead>
            <TableHead>발생 시각</TableHead>
            <TableHead>상태</TableHead>
            <TableHead>변화율</TableHead>
            <TableHead>이전가</TableHead>
            <TableHead>이후가</TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {events.map((event) => {
            const reason = insufficientReason(event)
            const isOk = event.status === 'ok' && event.changeRate != null
            return (
              <TableRow key={event.id}>
                <TableCell>
                  <div className="flex flex-col gap-1">
                    <span>{event.title}</span>
                    {reason && (
                      <span className="text-muted-foreground text-sm tabular-nums">
                        {`이전 기준: ${event.preAnchorAt ? formatKst(event.preAnchorAt) : '없음'} · 이후 기준: ${event.postAnchorAt ? formatKst(event.postAnchorAt) : '없음'}`}
                      </span>
                    )}
                  </div>
                </TableCell>
                <TableCell>
                  <EventTypeBadge eventType={event.eventType} />
                </TableCell>
                <TableCell>
                  <span className="tabular-nums">{formatKst(event.occurredAt)} KST</span>
                </TableCell>
                <TableCell>
                  <div className="flex flex-col items-start gap-1">
                    <ImpactStatusBadge status={event.status} />
                    {/* 어떤 자로 잰 수치인지 — 스냅샷 행과 나란히 놓일 때 같은 의미로 읽히지 않도록. */}
                    {anchorSourceLabel(event) && (
                      <span className="text-muted-foreground text-xs">{anchorSourceLabel(event)}</span>
                    )}
                  </div>
                </TableCell>
                <TableCell>
                  {isOk ? (
                    <span className={cn('tabular-nums', changeRateColorClass(event.changeRate!))}>
                      {formatChangeRate(event.changeRate!)}
                    </span>
                  ) : (
                    <span className="text-warning text-sm">{reason?.inlineLabel}</span>
                  )}
                </TableCell>
                <TableCell>
                  {isOk ? (
                    <span className="tabular-nums">{formatPrice(event.prePrice!)}</span>
                  ) : (
                    '—'
                  )}
                </TableCell>
                <TableCell>
                  {isOk ? (
                    <span className="tabular-nums">{formatPrice(event.postPrice!)}</span>
                  ) : (
                    '—'
                  )}
                </TableCell>
              </TableRow>
            )
          })}
        </TableBody>
      </Table>
    </div>
  )
}
