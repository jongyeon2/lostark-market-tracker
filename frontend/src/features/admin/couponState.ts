import { kstDateOf } from '@/lib/formatKst'
import type { Coupon } from '@/lib/schemas'

import type { State } from './StateIcon'

const SOON_DAYS = 7
const DAY_MS = 24 * 60 * 60 * 1000

/** 만료일 당일까지는 쓸 수 있다. */
export function isEnded(coupon: Coupon): boolean {
  return coupon.expiresAt < kstDateOf(Date.now())
}

function isBeforeStart(coupon: Coupon): boolean {
  return coupon.startsAt !== null && coupon.startsAt > kstDateOf(Date.now())
}

export function isUsable(coupon: Coupon): boolean {
  return !isEnded(coupon) && !isBeforeStart(coupon)
}

export function couponState(coupon: Coupon): { icon: State; label: string } {
  if (isEnded(coupon)) return { icon: 'none', label: '끝남' }
  if (isBeforeStart(coupon)) return { icon: 'none', label: '시작 전' }
  const soon = kstDateOf(Date.now() + SOON_DAYS * DAY_MS)
  return coupon.expiresAt <= soon ? { icon: 'warn', label: '곧 끝남' } : { icon: 'ok', label: '사용 가능' }
}

/** 끝난 쿠폰은 맨 아래로 보낸다. 끝나지 않은 것은 먼저 끝나는 순서, 끝난 것은 최근에 끝난 순서다. */
export function sortCoupons(coupons: Coupon[]): Coupon[] {
  const byEnd = [...coupons].sort((a, b) => a.expiresAt.localeCompare(b.expiresAt))
  return [...byEnd.filter((coupon) => !isEnded(coupon)), ...byEnd.filter(isEnded).reverse()]
}
