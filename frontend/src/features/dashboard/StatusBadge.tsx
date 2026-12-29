import { CircleCheck, CircleX, Clock, TriangleAlert, type LucideIcon } from 'lucide-react'

import { Badge } from '@/components/ui/badge'
import { cn } from '@/lib/utils'

/*
  StatusBadge: DASH-02 상태 계약을 배지 하나로 보여준다(의미색 + 한글 라벨 + lucide 아이콘).
  백엔드의 `status` 값 네 가지(SUCCESS / PARTIAL_SUCCESS / FAILED / NO_RUNS. PriceCollector.java /
  CollectionHealthResponse.java)를 08-UI-SPEC Status Badge Mapping에 연결한다(D-05). FAILED는
  별도의 '위험' 등급이며 PARTIAL_SUCCESS에 합치지 않는다. 그 밖의 값은 원래 status 문자열을 라벨로
  쓴 중립 배지가 된다(수집이 도는 동안의 RUNNING도 그렇다). 값을 숨기지도, 그 때문에 죽지도
  않는다(정직한 데이터 원칙). 색은 의미를 나타내는 '연한 배경 + 진한 텍스트' 유틸리티(index.css의
  --up/--down/--warning/--neutral)이며 blue-600 강조색이 아니다(강조색 ≠ 의미색).
  표시만 한다. status 문자열은 호출하는 쪽(HealthCard)이 넘긴다.
*/

type StatusMeta = { label: string; icon: LucideIcon; className: string }

const STATUS_MAP: Record<string, StatusMeta> = {
  SUCCESS: { label: '정상', icon: CircleCheck, className: 'bg-up/10 text-up' },
  PARTIAL_SUCCESS: { label: '일부 실패', icon: TriangleAlert, className: 'bg-warning/10 text-warning' },
  FAILED: { label: '전체 실패', icon: CircleX, className: 'bg-down/10 text-down' },
  NO_RUNS: { label: '수집 대기', icon: Clock, className: 'bg-neutral/10 text-neutral' },
}

// 모르는 status → 원래 문자열을 보여주는 중립 배지(08-UI-SPEC '그 외 미지값').
const UNKNOWN_CLASSNAME = 'bg-neutral/10 text-neutral'

export function StatusBadge({ status }: { status: string }) {
  const meta: StatusMeta =
    STATUS_MAP[status] ?? { label: status, icon: Clock, className: UNKNOWN_CLASSNAME }
  const Icon = meta.icon

  return (
    // `secondary` variant + 의미색 className: tailwind-merge가 bg/text 유틸리티에서 className을
    // 이기게 하므로 의미색이 variant 기본값을 덮는다. 라벨 글자는 14/600이고, lucide 아이콘은 항상
    // 있는 글자 라벨의 왼쪽에 둔다(아이콘만 쓰지 않는다).
    <Badge variant="secondary" className={cn(meta.className, 'text-sm font-semibold')}>
      <Icon aria-hidden="true" />
      {meta.label}
    </Badge>
  )
}
