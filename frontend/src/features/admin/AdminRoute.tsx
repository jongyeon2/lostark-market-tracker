import { AdminAuthProvider, useAdminAuth } from './auth/AdminAuthContext'
import { AdminLoginForm } from './auth/AdminLoginForm'
import { AdminConsolePage } from './AdminConsolePage'

/*
  /admin 전체 DOM 게이트(D-05, ADMINUI-06). 익명 상태에서는 <AdminLoginForm/>만 마운트된다. 콘솔
  하위 트리(쓰기 폼, 표, 버튼)는 비활성화되는 정도가 아니라 DOM에 아예 만들어지지 않는다. 로그인에
  성공해야 <AdminConsolePage/>가 마운트된다. AdminAuthProvider가 둘을 모두 감싸 로그인/로그아웃
  상태를 게이트 양쪽이 공유한다.
*/
export function AdminRoute() {
  return (
    <AdminAuthProvider>
      <AdminGate />
    </AdminAuthProvider>
  )
}

function AdminGate() {
  const { status } = useAdminAuth()
  return status === 'authenticated' ? <AdminConsolePage /> : <AdminLoginForm />
}
