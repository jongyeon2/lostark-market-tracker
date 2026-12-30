import { useSyncExternalStore } from 'react'

// Tailwind의 lg와 같은 값. 이 폭부터 홈은 표 옆에 고른 품목 카드를, 타임라인은 그래프 옆에 품목 목록을 둔다.
const query = window.matchMedia('(min-width: 64rem)')

function subscribe(onChange: () => void) {
  query.addEventListener('change', onChange)
  return () => query.removeEventListener('change', onChange)
}

/*
  넓은 화면과 휴대폰은 고른 품목의 위치가 다르다(옆 카드 / 누른 줄 바로 아래). CSS로 한쪽을 숨기면 차트를 두 번 그리므로
  화면 폭을 보고 하나만 그린다.
*/
export function useIsWide(): boolean {
  return useSyncExternalStore(subscribe, () => query.matches)
}
