import { kstDateOf } from '@/lib/formatKst'
import type { DailyVisit } from '@/lib/schemas'

const DAY_MS = 24 * 60 * 60 * 1000

/** 방문자를 세기 시작한 날. 그 전은 0명이 아니라 기록이 없는 것이다. */
const COUNTING_SINCE = '2026-12-31'

/** visitors가 null이면 아직 세기 전이다. */
export type VisitorDay = { date: string; visitors: number | null }

/** 오늘까지 14일. 서버는 아무도 오지 않은 날을 빼고 주므로 0명으로 채운다. */
export function visitorDays(visits: DailyVisit[], now: number): VisitorDay[] {
  const byDate = new Map(visits.map((visit) => [visit.date, visit.visitors]))
  return Array.from({ length: 14 }, (_, index) => {
    const date = kstDateOf(now - (13 - index) * DAY_MS)
    return { date, visitors: byDate.get(date) ?? (date >= COUNTING_SINCE ? 0 : null) }
  })
}
