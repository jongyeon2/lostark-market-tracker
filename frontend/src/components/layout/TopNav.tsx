import { NavLink } from 'react-router-dom'

import { ThemeToggle } from '@/components/layout/ThemeToggle'
import { cn } from '@/lib/utils'

/*
  FND-03: 최상위 라우트를 글자 라벨로 보여준다(UI-SPEC 메뉴 문구).

  Phase 28에서 메뉴 두 개를 대시보드로 합쳤다(DASH-01/DASH-02).
  - '보석'은 Phase 26에서 별도 라우트였다. 보석에는 id도 시계열도 없어서, 카드가 /timeline으로
    연결되는 그리드에 넣을 수 없었기 때문이다. 그 이유는 사라졌다. 카드가 더는 링크가
    아니므로(28-02에서 카드는 선택기가 되고 차트 링크가 따로 생겼다) 이동하지 않는 보석 카드도
    문제없이 들어간다. 값 여섯 개에 라우트 하나를 둘 이유는 없었다. (2부부터 보석은 거래소 일반
    품목이라 시계열과 차트 링크도 있다.)
  - '이벤트 영향'은 이미 보고 있던 품목을 두고 다른 화면으로 옮겨 가 선택기로 다시 고르게 했다.
    이제는 클릭한 품목 바로 아래에 렌더링된다.
  두 경로 모두 여전히 동작한다(main.tsx가 redirect한다). 사라진 것은 메뉴 항목뿐이다.
*/
const navItems = [
  { to: '/dashboard', label: '대시보드' },
  { to: '/timeline', label: '품목 타임라인' },
  { to: '/avatar', label: '아바타' },
  { to: '/adventure', label: '모험의 서' },
]

/*
  상단 고정 메뉴 바(UI-SPEC Layout: 보조 표면, 72px). 왼쪽 브랜드 블록 = 'Loaket' 워드마크(Fredoka
  + 그라데이션 초록, .brand-wordmark) + 부제(옛 이름 '로스트아크 시세 트래커'). 오른쪽은 글자
  NavLink이고, 활성 라우트는 강조색 blue-600(글자 + 밑줄)이다.

  로고 이미지는 뺐다(사용자 결정) — 워드마크가 브랜드를 충분히 지고, 아이콘은 탭 파비콘으로 남는다.
  브랜드는 링크다(→ /). 부제를 남기는 건 Loaket이 처음 보는 사람에게 무슨 사이트인지 안 보이기 때문
  — 이름은 브랜드, 부제는 설명이다. 헤더를 72px로 키우고 py로 위아래 여백을 줬다(로고가 위아래 선에
  붙어 답답하다는 피드백).
*/
export function TopNav() {
  return (
    <header className="bg-card sticky top-0 z-40 h-[4.5rem] border-b">
      {/* max-w는 AppLayout <main>과 반드시 같아야 브랜드·메뉴가 본문과 정렬된다. 함께 바꿀 것. */}
      <div className="mx-auto flex h-full max-w-[110rem] items-center justify-between px-8 py-3">
        <NavLink to="/" className="flex min-w-0 flex-col leading-tight" aria-label="Loaket 홈">
          <span className="brand-wordmark text-3xl">Loaket</span>
          {/* 부제는 좁은 화면에서 숨긴다 — nav 링크 자리를 확보(브랜드 이름은 항상 보임). */}
          <span className="text-muted-foreground hidden text-xs sm:block">로스트아크 시세 트래커</span>
        </NavLink>
        {/* 좁은 화면(<sm)에선 링크가 줄바꿈돼 지저분해지므로 gap을 줄이고 줄바꿈을 막는다.
            브랜드 부제도 <sm에선 숨겨 폭을 브랜드가 독점하지 않게 한다.

            <sm gap이 4→2인 이유(2026-07-20): 다크모드에서 테마 토글이 들어오며 375px에서 헤더가
            17px 넘쳐 **페이지 전체에 가로 스크롤**이 생겼다(실측 scrollWidth 377 > clientWidth 360;
            토글을 숨기면 360으로 딱 맞았다). gap을 8px로 줄이면 375px에서 정확히 들어간다.
            ⚠️ 320px는 이걸로도 안 된다 — 토글을 빼도 20px 넘친다(즉 토글 이전부터의 문제).
            브랜드 + 링크 4개를 320px에 넣으려면 축소가 아니라 별도의 반응형 네비(오버플로 메뉴)가
            필요하고, 그건 이 변경의 범위가 아니다. */}
        <nav className="flex shrink-0 items-center gap-2 sm:gap-6">
          {navItems.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              className={({ isActive }) =>
                cn(
                  'text-sm font-semibold whitespace-nowrap transition-colors',
                  isActive
                    ? 'text-primary underline underline-offset-8'
                    : 'text-muted-foreground hover:text-foreground',
                )
              }
            >
              {item.label}
            </NavLink>
          ))}
          {/* 테마 토글은 라우트가 아니므로 링크 목록 뒤, 살짝 띄워 붙인다. */}
          <ThemeToggle />
        </nav>
      </div>
    </header>
  )
}