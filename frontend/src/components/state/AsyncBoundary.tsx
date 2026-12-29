import type { ReactNode } from 'react'

import { LoadingState } from '@/components/state/LoadingState'
import { EmptyState } from '@/components/state/EmptyState'
import { ErrorState } from '@/components/state/ErrorState'

type AsyncStatus = 'pending' | 'error' | 'success'

interface AsyncBoundaryProps {
  /** React Query 결과 상태. */
  status: AsyncStatus
  /** 성공한 응답이 논리적으로 비어 있으면 true(예: data.length === 0). */
  isEmpty?: boolean
  /** 쿼리를 다시 실행한다. ErrorState의 '다시 불러오기' 버튼에 전달된다(D-02 재시도 흐름). */
  onRetry?: () => void
  /** 화면별로 EmptyState 제목 줄을 바꿀 때 쓴다(선택, 기본값은 공용 문구). */
  emptyHeading?: string
  /** 화면별로 EmptyState 본문 줄을 바꿀 때 쓴다(선택). */
  emptyBody?: string
  /** 화면별로 ErrorState 메시지를 바꿀 때 쓴다(선택, 기본값은 공용 조회 화면 문구). */
  errorMessage?: string
  /** 성공 화면. 각 화면은 이 경로만 작성한다. */
  children: ReactNode
}

/*
  D-08: React Query 결과를 알맞은 공용 상태 컴포넌트에 연결하는 얇은 범용 래퍼. 덕분에 각 화면은
  성공 경로만 작성한다(분기가 한곳에 모이고 테스트할 수 있다).
    pending            -> LoadingState
    error              -> ErrorState(onRetry)   ('다시 불러오기'가 쿼리를 다시 실행한다, D-02)
    success && isEmpty -> EmptyState
    success            -> children
  직접 조회하지 않으며, 이 플래그들 말고는 데이터 타입에 대해 아무것도 가정하지 않는다.
*/
export function AsyncBoundary({
  status,
  isEmpty = false,
  onRetry,
  emptyHeading,
  emptyBody,
  errorMessage,
  children,
}: AsyncBoundaryProps) {
  if (status === 'pending') return <LoadingState />
  // heading/body/message가 undefined면 ErrorState/EmptyState의 기본값을 쓴다(공개 화면은 그대로).
  if (status === 'error') return <ErrorState onRetry={onRetry ?? (() => {})} message={errorMessage} />
  if (isEmpty) return <EmptyState heading={emptyHeading} body={emptyBody} />
  return <>{children}</>
}