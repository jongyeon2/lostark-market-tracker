import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClientProvider } from '@tanstack/react-query'
import { createBrowserRouter, Navigate, RouterProvider } from 'react-router-dom'

import { queryClient } from '@/lib/queryClient'
import { AppLayout } from '@/components/layout/AppLayout'
import { RootErrorBoundary } from '@/components/RootErrorBoundary'
import { DashboardPage } from '@/features/dashboard/DashboardPage'
import { TimelinePage } from '@/features/timeline/TimelinePage'
import { AvatarPage } from '@/features/market/AvatarPage'
import { AdventurePage } from '@/features/market/AdventurePage'
import { AdminRoute } from '@/features/admin/AdminRoute'
import './index.css'

/*
  D-03: 실제 경로를 쓰는 React Router. 새로고침 / 딥링크 / 브라우저 뒤로 가기가 모두
  동작한다(메모리에서만 탭을 바꾸는 방식은 채택하지 않았다). 공개 화면은 항상 떠 있는 AppLayout 셸
  아래에 있고 /는 /dashboard로 redirect한다. 라우트 트리를 다시 짜지 않고도 필터 상태를 URL
  searchParams로 넣을 수 있는 구조다(D-04).
*/
const router = createBrowserRouter([
  {
    path: '/',
    element: <AppLayout />,
    errorElement: <RootErrorBoundary />,
    children: [
      { index: true, element: <Navigate to="/dashboard" replace /> },
      { path: 'dashboard', element: <DashboardPage /> },
      { path: 'timeline', element: <TimelinePage /> },
      { path: 'avatar', element: <AvatarPage /> },
      { path: 'adventure', element: <AdventurePage /> },
      // /gems·/impact 는 Phase 28에서 대시보드로 흡수됐다. 라우트는 redirect로 남긴다 —
      // 북마크·기존 링크가 404로 죽지 않게(경로를 지우는 것과 목적지를 옮기는 것은 다르다).
      { path: 'impact', element: <Navigate to="/dashboard" replace /> },
      { path: 'gems', element: <Navigate to="/dashboard" replace /> },
    ],
  },
  // 관리자 콘솔(D-04): 형제 최상위 라우트다. 공개 TopNav가 없는 별도 셸이며 URL을 직접 입력해야만
  // 들어간다. 위의 공개 화면 가지와는 서로 영향을 주지 않는다.
  { path: '/admin', element: <AdminRoute /> },
])

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>
  </StrictMode>,
)