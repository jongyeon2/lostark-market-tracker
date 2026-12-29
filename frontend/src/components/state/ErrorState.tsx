import { RefreshCw, TriangleAlert } from 'lucide-react'

import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'

// FND-04 / D-07: 공용 오류 상태. destructive 토큰을 쓴 UI-SPEC 오류 문구(문제 + 해결 방법)와,
// onRetry에 연결된 "다시 불러오기" 주 버튼으로 이루어진다(D-02 사용자 재시도 흐름을 완성한다).
// 사용자용 문구만 있고 예외나 스택 원문은 렌더링하지 않는다(T-0703-03).
const DEFAULT_MESSAGE =
  '백엔드에 연결하지 못했어요. seed 백엔드(:8080)가 켜져 있는지 확인하고 다시 불러오세요.'

export function ErrorState({
  onRetry,
  message = DEFAULT_MESSAGE,
}: {
  onRetry: () => void
  message?: string
}) {
  return (
    <div className="flex flex-col items-center gap-4 py-16">
      <Alert variant="destructive" className="max-w-md">
        <TriangleAlert />
        <AlertTitle>연결 오류</AlertTitle>
        <AlertDescription>{message}</AlertDescription>
      </Alert>
      <Button onClick={onRetry}>
        <RefreshCw />
        다시 불러오기
      </Button>
    </div>
  )
}