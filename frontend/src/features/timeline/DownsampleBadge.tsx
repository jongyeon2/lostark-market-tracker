import { Badge } from '@/components/ui/badge'
import { bucketWidthLabel } from '@/features/timeline/eventMarkers'

// 정직한 다운샘플 표시(D-08, TIME-03). 응답이 버킷 평균이면 중립 slate 배지가 그렇다고 알린다:
// '버킷 평균 · 1시간'/'1일'(원래 값 'hour'/'day'도, 09-UI-SPEC 초안의 '1h'도 아니다). 원본 데이터면
// 아무것도 그리지 않는다. 위치(예: 차트 오른쪽 위)는 쓰는 쪽(TimelinePage)이 정하고, 이 컴포넌트는
// 배지만 그린다.
export function DownsampleBadge({
  downsampled,
  bucketWidth,
}: {
  downsampled: boolean
  bucketWidth: string | null
}) {
  if (!downsampled) return null
  const label = bucketWidthLabel(bucketWidth)
  return (
    <Badge variant="secondary" title={`이 구간은 원본이 아니라 ${label} 단위 버킷 평균입니다.`}>
      버킷 평균 · {label}
    </Badge>
  )
}
