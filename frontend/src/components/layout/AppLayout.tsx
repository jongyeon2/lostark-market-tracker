import { useEffect } from 'react'
import { Outlet } from 'react-router-dom'

import { TabBar } from '@/components/layout/TabBar'
import { TopNav } from '@/components/layout/TopNav'
import { reportVisit } from '@/lib/visit'

/*
  모든 공개 화면의 틀: 위쪽 헤더, 본문, 휴대폰의 아래쪽 탭. 라우터가 지금 화면을 <Outlet/>에 그린다.
  본문 폭은 헤더와 같은 page-container(index.css)를 쓴다. 휴대폰에서는 탭에 가리지 않도록 아래를 비워 둔다.
  관리자 화면은 이 틀을 쓰지 않으므로 방문자로 세지 않는다.
*/
export function AppLayout() {
  useEffect(reportVisit, [])

  return (
    <div className="bg-background min-h-screen">
      <TopNav />
      <main className="page-container pt-6 pb-28 md:pt-8 md:pb-16">
        <Outlet />
      </main>
      <TabBar />
    </div>
  )
}
