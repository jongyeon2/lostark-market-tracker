import { kstDateOf } from '@/lib/formatKst'

const LAST_VISIT_KEY = 'last-visit'

/**
 * 이 브라우저에서 오늘(한국 날짜) 처음 열었으면 서버에 방문자 1명을 알린다. 마지막으로 알린 날짜만 브라우저에 적어 두고,
 * 누구인지 알 수 있는 값은 만들지도 보내지도 않는다.
 *
 * 날짜를 적을 수 없는 브라우저에서는 열 때마다 새 방문자가 되므로 세지 않는다. 개발 서버에서도 세지 않는다.
 */
export function reportVisit(): void {
  if (import.meta.env.DEV) return
  const today = kstDateOf(Date.now())
  try {
    if (localStorage.getItem(LAST_VISIT_KEY) === today) return
    localStorage.setItem(LAST_VISIT_KEY, today)
  } catch {
    return
  }
  fetch('/api/visits', { method: 'POST', keepalive: true })
    .then((res) => {
      if (!res.ok) throw new Error(`visit ${res.status}`)
    })
    // 알리지 못했으면 적어 둔 날짜를 지워 다음에 열 때 다시 알린다.
    .catch(() => localStorage.removeItem(LAST_VISIT_KEY))
}
