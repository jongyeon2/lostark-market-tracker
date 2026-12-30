import { useSearchParams } from 'react-router-dom'

import type { ClassGroup } from './classes'
import { PARTS } from './parts'

/*
  고른 직업과 부위를 주소에 둔다(/avatar?class=바드&part=20010). 새로고침하거나 뒤로 가도 그대로 열린다.
  주소에 없거나 모르는 값이면 첫 직업과 무기를 보여 준다.
*/
export function useAvatarParams(groups: readonly ClassGroup[]) {
  const [params, setParams] = useSearchParams()
  const names = groups.flatMap((g) => g.classes.map((c) => c.name))

  const characterClass = names.find((name) => name === params.get('class')) ?? names[0]
  const part = PARTS.find((p) => p.code === params.get('part')) ?? PARTS[0]

  function update(key: string, value: string, current: string) {
    // 이미 고른 것을 또 누르면 아무것도 하지 않는다. 그러지 않으면 같은 화면이 방문 기록에 쌓여 뒤로 가기를 여러 번 눌러야 한다.
    if (value === current) return
    setParams((prev) => {
      prev.set(key, value)
      return prev
    })
  }

  return {
    characterClass,
    part,
    setClass: (name: string) => update('class', name, characterClass),
    setPart: (code: string) => update('part', code, part.code),
  }
}
