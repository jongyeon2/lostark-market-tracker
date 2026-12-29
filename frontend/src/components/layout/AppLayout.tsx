import { Outlet } from 'react-router-dom'

import { TopNav } from '@/components/layout/TopNav'

/*
  FND-03 앱 셸: 항상 떠 있는 상단 메뉴 + 라우트 콘텐츠 영역. 콘텐츠는 최대 너비가 제한되고 좌우
  여백이 32px이며, 각 라우트에서 시선이 가장 먼저 가는 곳이다. 라우터가 활성 페이지를 <Outlet/>에
  렌더링한다.

  너비는 90rem → 100rem → 110rem으로 넓혔다. 100rem 단계에서 대시보드의 대칭 320px 측면 카드 사이
  가운데가 이벤트 영향 표(754px 필요)를 담을 만큼 넓어졌다. 110rem에 측면 열을 18rem으로
  줄이면(2026-07-20, 사용자 결정) 가운데가 약 1088px(1760 − 여백 64 − 간격 96 − 288 − 288)이 된다.
  품목 카드와 그 아래 이벤트 영향 구역 모두 넓을 때 더 잘 읽히고, 표도 최소 너비를 겨우 넘는 대신
  여유가 생긴다.

  이 때문에 가로 스크롤이 생기지는 않는다. 대시보드 그리드의 가운데가 minmax(0,1fr)이라, 화면이
  좁아지면 넘치는 대신 줄어들어 맞춘다. 실제로 넘칠 위험이 있는 것은 이벤트 영향 표 자체의 최소
  너비이고, 가운데를 넓히면 그 위험에서 멀어진다.

  TopNav도 같은 값을 써서 브랜드와 메뉴가 아래 콘텐츠와 나란히 맞는다. 둘은 함께 바꿔야 한다.
  /timeline도 이 셸을 함께 쓰며 차트가 넓어질 뿐이다.
*/
export function AppLayout() {
  return (
    <div className="bg-background min-h-screen">
      <TopNav />
      <main className="mx-auto max-w-[110rem] px-8 py-8">
        <Outlet />
      </main>
    </div>
  )
}