import { useEffect, useRef } from 'react'

/*
  휴대폰에서 옆으로 넘기는 버튼 줄에 쓴다. 고른 버튼을 가운데로 옮겨, 고른 것이 화면 밖에 숨지 않고 옆에 더 있다는 것도
  보이게 한다. 넓은 화면처럼 넘칠 것이 없으면 아무 일도 하지 않는다. 줄에는 위치 기준이 될 relative가 있어야 한다.
*/
export function useActiveInView(active: string) {
  const rowRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const row = rowRef.current
    const button = row?.querySelector<HTMLElement>('[aria-pressed="true"]')
    if (row && button) row.scrollTo({ left: button.offsetLeft - (row.clientWidth - button.offsetWidth) / 2 })
  }, [active])

  return rowRef
}
