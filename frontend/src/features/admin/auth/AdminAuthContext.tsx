import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'

import { probeAdminSecret, setAdminUnauthorizedHandler } from '@/lib/api'

import { clearAdminSecret, getAdminSecret, setAdminSecret } from './adminSecret'

/*
  관리자 세션을 책임지는 곳. /admin 게이트 전체를 움직인다.
   - login(secret)은 부수 효과가 없는 확인 요청을 보낸다(D-02): 200이면 비밀값 저장 + 인증됨,
     401이면 인라인 거절 문구(ADMINUI-02, 익명 유지), 예외면 연결 실패 문구.
   - 마운트할 때 sessionStorage에서 되살려 새로고침해도 세션이 유지된다(D-01, ADMINUI-01).
   - api.ts의 401 훅을 등록해, 로그인 뒤 관리자 요청이 401을 받으면 자동 로그아웃한다(D-03).
  비밀값은 adminSecret.ts와 로그인 입력란 밖으로 나가지 않는다. 이 컨텍스트도 들고 있지 않다.
*/
type AdminStatus = 'anonymous' | 'authenticated'

type AdminAuthValue = {
  status: AdminStatus
  notice: string | null
  login: (secret: string) => Promise<void>
  logout: (reason?: string) => void
}

// UI-SPEC Copywriting Contract에 적힌 로그인 게이트 문구 그대로다.
const REJECTED_COPY = '시크릿이 올바르지 않습니다. 다시 확인해 주세요.'
const CONNECTION_COPY =
  '백엔드에 연결하지 못했어요. admin 백엔드(:8080)가 켜져 있는지 확인하고 다시 시도하세요.'
const SESSION_EXPIRED_COPY = '세션이 만료되어 로그아웃되었습니다. 시크릿을 다시 입력해 주세요.'

const AdminAuthContext = createContext<AdminAuthValue | null>(null)

export function AdminAuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<AdminStatus>(() =>
    getAdminSecret() ? 'authenticated' : 'anonymous',
  )
  const [notice, setNotice] = useState<string | null>(null)

  async function login(secret: string): Promise<void> {
    try {
      const ok = await probeAdminSecret(secret)
      if (ok) {
        setAdminSecret(secret)
        setStatus('authenticated')
        setNotice(null)
      } else {
        // 백엔드가 비밀값을 거절했다(401). 연결 실패와는 다르다.
        setNotice(REJECTED_COPY)
      }
    } catch {
      // 확인 요청에서 네트워크 오류나 5xx가 났다. 비밀값이 틀린 것이 아니라 백엔드에 닿지 못한
      // 것이다.
      setNotice(CONNECTION_COPY)
    }
  }

  function logout(reason?: string): void {
    clearAdminSecret()
    setStatus('anonymous')
    setNotice(reason ?? null)
  }

  useEffect(() => {
    // 전역 401 처리(D-03): 비밀값이 바뀌거나 만료되면 세션을 로그인 화면으로 되돌린다.
    setAdminUnauthorizedHandler(() => logout(SESSION_EXPIRED_COPY))
    return () => setAdminUnauthorizedHandler(() => {})
    // provider가 살아 있는 동안 한 번만 등록한다. 핸들러는 변하지 않는 상태 setter만 참조한다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  return (
    <AdminAuthContext.Provider value={{ status, notice, login, logout }}>
      {children}
    </AdminAuthContext.Provider>
  )
}

export function useAdminAuth(): AdminAuthValue {
  const ctx = useContext(AdminAuthContext)
  if (!ctx) {
    throw new Error('useAdminAuth must be used within an AdminAuthProvider')
  }
  return ctx
}
