import { NavLink, Outlet } from 'react-router-dom'

import logo from '@/assets/logo.webp'
import { cn } from '@/lib/utils'

import { useAdminAuth } from './auth/AdminAuthContext'

const TABS = [
  { to: '/admin', label: '현황' },
  { to: '/admin/coupons', label: '쿠폰' },
  { to: '/admin/events', label: '이벤트' },
]

/** 관리자 화면의 틀. 휴대폰에서는 메뉴가 로고 아래 한 줄로 내려간다. */
export function AdminLayout() {
  const { logout } = useAdminAuth()

  return (
    <div className="bg-background min-h-screen">
      <header className="bg-background sticky top-0 z-40 border-b">
        <div className="page-container flex flex-wrap items-center gap-x-3 py-2 md:h-16 md:flex-nowrap md:py-0">
          <img src={logo} alt="Loaket" width={480} height={120} className="h-9 w-auto md:h-10" />
          <span className="bg-muted rounded-lg px-2.5 py-1 text-sm font-semibold">관리자</span>
          <nav aria-label="관리자 메뉴" className="order-last mt-2 flex w-full gap-1 md:order-none md:mt-0 md:ml-6 md:w-auto">
            {TABS.map((tab) => (
              <NavLink
                key={tab.to}
                to={tab.to}
                end
                className={({ isActive }) =>
                  cn(
                    'focus-visible:ring-ring flex h-11 flex-1 items-center justify-center rounded-xl px-4.5 font-semibold whitespace-nowrap transition-colors focus-visible:ring-2 focus-visible:outline-none md:flex-none',
                    isActive ? 'bg-selected text-primary' : 'hover:bg-accent',
                  )
                }
              >
                {tab.label}
              </NavLink>
            ))}
          </nav>
          <button
            type="button"
            onClick={() => logout()}
            className="hover:bg-accent focus-visible:ring-ring -mr-2 ml-auto h-11 rounded-xl px-2 focus-visible:ring-2 focus-visible:outline-none"
          >
            로그아웃
          </button>
        </div>
      </header>
      <main className="page-container break-keep pt-6 pb-16 md:pt-8">
        <Outlet />
      </main>
    </div>
  )
}
