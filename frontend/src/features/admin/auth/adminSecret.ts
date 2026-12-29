/*
  sessionStorage의 관리자 비밀값을 읽고 쓰는 유일한 모듈(D-01, ADMINUI-01).
  localStorage가 아니라 sessionStorage를 일부러 쓴다. 새로고침하면 세션이 되살아나지만 탭을 닫으면
  비밀값이 사라져, 노출되는 시간이 최소가 된다. 값은 setAdminSecret으로만 쓰며 어디에서도 로그로
  남기거나 렌더링하지 않는다(불변 조건).
*/
const ADMIN_SECRET_KEY = 'lostark.admin.secret'

export function getAdminSecret(): string | null {
  return window.sessionStorage.getItem(ADMIN_SECRET_KEY)
}

export function setAdminSecret(secret: string): void {
  window.sessionStorage.setItem(ADMIN_SECRET_KEY, secret)
}

export function clearAdminSecret(): void {
  window.sessionStorage.removeItem(ADMIN_SECRET_KEY)
}
