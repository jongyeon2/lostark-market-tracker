import { NavLink } from 'react-router-dom'

import logo from '@/assets/logo.webp'
import { NAV_ITEMS } from '@/components/layout/navItems'
import { ThemeToggle } from '@/components/layout/ThemeToggle'
import { cn } from '@/lib/utils'

/*
  위쪽 헤더: 왼쪽 로고, 가운데 메뉴, 오른쪽 테마 버튼. 양쪽 칸의 폭을 같게(1fr) 두어 메뉴가 로고 폭과 관계없이 화면
  가운데에 온다. 휴대폰에서는 메뉴를 숨기고 TabBar가 대신한다.
*/
export function TopNav() {
  return (
    <header className="bg-background sticky top-0 z-40 border-b">
      <div className="page-container grid h-16 grid-cols-[1fr_auto] items-center md:grid-cols-[1fr_auto_1fr]">
        <NavLink
          to="/"
          aria-label="Loaket 홈"
          className="focus-visible:ring-ring justify-self-start rounded-md focus-visible:ring-2 focus-visible:outline-none"
        >
          <img src={logo} alt="" width={480} height={120} className="h-9 w-auto md:h-10" />
        </NavLink>
        <nav aria-label="주 메뉴" className="hidden items-center gap-8 md:flex">
          {NAV_ITEMS.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              className={({ isActive }) =>
                cn(
                  'focus-visible:ring-ring rounded-md py-2 font-semibold whitespace-nowrap transition-colors',
                  'focus-visible:ring-2 focus-visible:outline-none',
                  isActive ? 'text-primary' : 'hover:text-primary',
                )
              }
            >
              {item.label}
            </NavLink>
          ))}
        </nav>
        <div className="justify-self-end">
          <ThemeToggle />
        </div>
      </div>
    </header>
  )
}
