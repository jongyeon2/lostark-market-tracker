import { Button } from '@/components/ui/button'

import { useAdminAuth } from './auth/AdminAuthContext'
import { CollectionSection } from './CollectionSection'
import { CouponSection } from './CouponSection'
import { EventSection } from './EventSection'
import { WatchlistSection } from './WatchlistSection'

/*
  인증된 콘솔 셸(D-06). 헤더 바(왼쪽 Display '관리자 콘솔', 오른쪽 '로그아웃'. 공개 TopNav는 일부러
  넣지 않아 관리자 화면임이 분명하다) 아래에 구역 카드들을 한 페이지에 세로로 쌓는다(구역 간격
  xl/32). 구역마다 컴포넌트가 따로 있어, 구역을 고칠 때 이 셸은 건드리지 않는다.
*/
export function AdminConsolePage() {
  const { logout } = useAdminAuth()

  return (
    <div className="bg-background min-h-screen">
      <header className="bg-card border-b">
        <div className="mx-auto flex max-w-3xl items-center justify-between px-8 py-4">
          <span className="text-[28px] leading-tight font-semibold">관리자 콘솔</span>
          <Button variant="outline" onClick={() => logout()}>
            로그아웃
          </Button>
        </div>
      </header>
      <main className="mx-auto max-w-3xl space-y-8 px-8 py-8">
        <EventSection />
        <CouponSection />
        <WatchlistSection />
        <CollectionSection />
      </main>
    </div>
  )
}
