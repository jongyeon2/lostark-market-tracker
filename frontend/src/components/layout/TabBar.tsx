import { NavLink } from 'react-router-dom'

import { NAV_ITEMS } from '@/components/layout/navItems'
import { cn } from '@/lib/utils'

/*
  휴대폰의 아래쪽 탭. 엄지가 닿는 곳에 메뉴를 둔다. 아이폰의 홈 막대에 가리지 않도록 safe-area만큼 아래를 띄운다
  (index.html의 viewport-fit=cover가 있어야 값이 들어온다).
*/
export function TabBar() {
  return (
    <nav
      aria-label="주 메뉴"
      className="bg-background fixed inset-x-0 bottom-0 z-40 border-t pb-[env(safe-area-inset-bottom)] md:hidden"
    >
      <ul className="grid grid-cols-4">
        {NAV_ITEMS.map(({ to, shortLabel, Icon }) => (
          <li key={to}>
            <NavLink
              to={to}
              className={({ isActive }) =>
                cn(
                  'focus-visible:ring-ring flex h-16 flex-col items-center justify-center gap-1 text-xs font-medium',
                  'focus-visible:ring-2 focus-visible:outline-none focus-visible:ring-inset',
                  isActive && 'text-primary font-semibold',
                )
              }
            >
              <Icon className="size-5.5" aria-hidden="true" />
              {shortLabel}
            </NavLink>
          </li>
        ))}
      </ul>
    </nav>
  )
}
