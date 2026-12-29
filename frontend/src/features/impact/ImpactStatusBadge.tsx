import { CircleCheck, TriangleAlert } from 'lucide-react'

import { Badge } from '@/components/ui/badge'
import { cn } from '@/lib/utils'
import { STATUS_BADGE_META } from '@/features/impact/impactFormat'
import { EVENT_MARKERS } from '@/features/timeline/eventMarkers'
import type { EventImpactStatus, EventType } from '@/lib/schemas'

// ImpactStatusBadge: D-07 상태 계약을 배지 하나로 보여준다(의미색 + 한글 라벨 + lucide 아이콘).
// Phase-8 StatusBadge와 같은 모양이다. ok → "비교 가능"(초록 bg-up/10 text-up), insufficient_data →
// "데이터 부족"(노랑 bg-warning/10 text-warning). 아이콘에는 항상 글자 라벨이 함께 있다(아이콘만
// 쓰지 않고, 색만으로 의미를 전하지 않는다).
export function ImpactStatusBadge({ status }: { status: EventImpactStatus }) {
  const meta = STATUS_BADGE_META[status]
  const Icon = status === 'ok' ? CircleCheck : TriangleAlert
  return (
    <Badge variant="secondary" className={cn(meta.className, 'text-sm font-semibold')}>
      <Icon aria-hidden="true" />
      {meta.label}
    </Badge>
  )
}

// EventTypeBadge: Phase-9 EVENT_MARKERS의 색 토큰을 다시 쓴다(D-07). 테두리와 글자가 유형 색인
// 외곽선 배지이고 한글 koLabel을 함께 보여준다(색 + 라벨, 색만 쓰지 않는다).
export function EventTypeBadge({ eventType }: { eventType: EventType }) {
  const m = EVENT_MARKERS[eventType]
  return (
    <Badge
      variant="outline"
      style={{ borderColor: m.color, color: m.color }}
      className="text-sm font-semibold"
    >
      {m.koLabel}
    </Badge>
  )
}
