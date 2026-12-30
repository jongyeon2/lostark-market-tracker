import { useEffect, useState } from 'react'

const KEY = 'collected-tomes'

/*
  다 모은 수집품을 이 브라우저에 저장한다(localStorage). 로그인이 없어 서버에는 누구의 것인지 구분해 둘 수 없다.
  그래서 다른 기기에서는 보이지 않고, 브라우저에서 사이트 데이터를 지우면 함께 사라진다.
*/
export function useCollected() {
  const [collected, setCollected] = useState(read)
  // 저장을 막아 둔 브라우저인지. 그래도 체크는 할 수 있지만 다른 화면으로 가면 사라지므로 화면에서 알려 준다.
  const [saveFailed, setSaveFailed] = useState(false)

  // 다른 탭에서 체크한 것도 바로 반영한다. 그러지 않으면 이 탭에서 저장할 때 그쪽에서 체크한 것을 지운다.
  useEffect(() => {
    const onStorage = () => setCollected(read())
    window.addEventListener('storage', onStorage)
    return () => window.removeEventListener('storage', onStorage)
  }, [])

  function mark(ids: readonly number[], done: boolean) {
    const next = new Set(collected)
    for (const id of ids) {
      if (done) next.add(id)
      else next.delete(id)
    }
    setCollected(next)
    try {
      localStorage.setItem(KEY, JSON.stringify([...next]))
      setSaveFailed(false)
    } catch {
      setSaveFailed(true)
    }
  }

  return { collected, mark, saveFailed }
}

function read(): ReadonlySet<number> {
  try {
    const saved: unknown = JSON.parse(localStorage.getItem(KEY) ?? '[]')
    return new Set(Array.isArray(saved) ? saved.filter((id) => typeof id === 'number') : [])
  } catch {
    return new Set()
  }
}
