import { EVENT_MARKERS } from '@/features/timeline/eventMarkers'
import type { EventType } from '@/lib/schemas'

// 모든 eventType의 색 견본 + 한글 라벨을 가로로 늘어놓은 범례(D-01, TIME-04). 현재 기간에 없는
// 유형이 있어도 항상 전부 그린다. 색↔의미를 익힌 것이 흔들리지 않게 하려는 것이다(09-UI-SPEC).
// 색만으로 의미를 전하지 않는다. 모든 견본에 글자 라벨이 붙는다.
export function EventMarkerLegend() {
  const entries = Object.entries(EVENT_MARKERS) as [EventType, { color: string; koLabel: string }][]
  return (
    <ul className="flex flex-wrap items-center gap-4" aria-label="이벤트 마커 범례">
      {entries.map(([type, { color, koLabel }]) => (
        <li key={type} className="flex items-center gap-1 text-sm font-semibold">
          <span
            className="inline-block size-3 rounded-sm"
            style={{ backgroundColor: color }}
            aria-hidden="true"
          />
          {koLabel}
        </li>
      ))}
    </ul>
  )
}
