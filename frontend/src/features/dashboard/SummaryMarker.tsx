import { Gauge, ShieldAlert, type LucideIcon } from 'lucide-react'

import { cn } from '@/lib/utils'

/*
  SummaryMarker: 있을 때만 보이는 summaryMessage 진단 마커(D-06). 아는 분류마다 고정된 한글 라벨을
  그리고, 그 외에는 아무것도 그리지 않는다. summaryMessage 원문을 DOM에 그대로 내보내지 않는다.
  백엔드 응답에는 설계상 비밀값 필드가 없고(DASH-02) 여기서도 아는 분류만 연결하므로,
  토큰·스택·비밀값이 화면에 닿을 길이 없다. AUTH_ERROR는 down/빨강, RATE_LIMITED는 warning/노랑으로
  보이고, null(또는 연결되지 않은 값)이면 null을 반환한다.
  표시만 한다. 값은 호출하는 쪽(HealthCard)이 넘긴다.
*/

type MarkerMeta = { label: string; icon: LucideIcon; className: string }

const MARKER_MAP: Record<string, MarkerMeta> = {
  AUTH_ERROR: { label: '인증 오류', icon: ShieldAlert, className: 'text-down' },
  RATE_LIMITED: { label: '레이트리밋', icon: Gauge, className: 'text-warning' },
}

export function SummaryMarker({ summaryMessage }: { summaryMessage: string | null }) {
  // null이거나 연결되지 않은 값 → 아무것도 그리지 않는다. 원문은 절대 내보내지 않는다(비밀값이 샐
  // 길이 없다).
  const meta = summaryMessage === null ? undefined : MARKER_MAP[summaryMessage]
  if (!meta) return null
  const Icon = meta.icon

  return (
    // 라벨 14/600 한 줄. 아이콘은 왼쪽이고 글자 라벨이 항상 있다(색만 / 아이콘만 쓰지 않는다).
    <p className={cn('flex items-center gap-1 text-sm font-semibold', meta.className)}>
      <Icon aria-hidden="true" className="size-4" />
      {meta.label}
    </p>
  )
}
