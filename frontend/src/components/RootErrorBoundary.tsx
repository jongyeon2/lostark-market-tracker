import { useRouteError } from 'react-router-dom'

import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'

/*
  최상위 대체 화면(React Router errorElement). 렌더링이나 라우트에서 오류가 던져지면 흰 화면 대신
  이 카드를 보여준다(T-0703-02). 사용자용 문구만 렌더링하고 예외·스택·응답 본문 원문은 화면에 새지
  않는다(T-0703-03). 자세한 내용은 개발 콘솔에만 남긴다.
*/
export function RootErrorBoundary() {
  const error = useRouteError()
  if (import.meta.env.DEV) {
    // eslint-disable-next-line no-console
    console.error(error)
  }

  return (
    <div className="bg-background flex min-h-screen items-center justify-center p-8">
      <Card className="max-w-md">
        <CardHeader>
          <CardTitle>예기치 못한 오류가 발생했어요</CardTitle>
        </CardHeader>
        <CardContent>
          <p className="text-muted-foreground text-base">
            화면을 새로고침해 주세요. 문제가 계속되면 seed 백엔드(:8080) 상태를 확인하세요.
          </p>
        </CardContent>
      </Card>
    </div>
  )
}