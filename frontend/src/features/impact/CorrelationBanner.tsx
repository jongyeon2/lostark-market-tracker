import { Info } from 'lucide-react'

import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'

// "해석에 주의하세요" 상시 안내(D-10, IMPCT-04). 이 프로젝트의 신뢰성을 대표하는 문구다. 표보다
// 먼저 읽히고 항상 보인다. 닫기 버튼은 없다. 숨길 수 있으면 과잉 해석을 막는 의미가 사라지기
// 때문이다. variant는 `default`(중립 slate. 빨간 오류용이 아니라 기본 Alert variant다. 오류가
// 아니라 해석 안내이므로 빨간색으로 잘못된 신호를 주지 않는다)이고, lucide Info 아이콘을 쓴다(경고
// 삼각형이 아니다). 배치(콘텐츠 위쪽, 전체 너비)는 쓰는 쪽(ItemImpactSection)의 책임이다. 표시만
// 한다: 상태도 닫기 콜백도 없다.
export function CorrelationBanner({ className }: { className?: string }) {
  return (
    <Alert className={className}>
      <Info />
      <AlertTitle>해석에 주의하세요</AlertTitle>
      <AlertDescription>
        이벤트와 가격 변동이 비슷한 시점에 나타났다는 의미일 뿐, 이벤트가 가격을 움직였다는 근거는 아닙니다.
      </AlertDescription>
    </Alert>
  )
}