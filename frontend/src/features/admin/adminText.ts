import { koreanDate } from '@/lib/dateText'
import { formatKstShort, kstDateOf } from '@/lib/formatKst'

const DAY_MS = 24 * 60 * 60 * 1000

export const LOAD_ERROR = '서버에서 정보를 받지 못했어요. 잠시 후 다시 시도해 주세요.'
export const SAVE_ERROR = '저장하지 못했어요. 잠시 후 다시 시도해 주세요.'

/** "오늘 10:05", "어제 10:05", 더 오래됐으면 "12월 29일 10:05". 한국 시각이다. */
export function dayAndTime(at: number): string {
  const time = formatKstShort(at).slice(-5)
  const date = kstDateOf(at)
  if (date === kstDateOf(Date.now())) return `오늘 ${time}`
  if (date === kstDateOf(Date.now() - DAY_MS)) return `어제 ${time}`
  return `${koreanDate(date)} ${time}`
}

/** "3분 전" */
export function minutesAgo(at: number): string {
  const minutes = Math.max(0, Math.floor((Date.now() - at) / 60_000))
  if (minutes < 1) return '방금'
  if (minutes < 60) return `${minutes}분 전`
  return `${Math.floor(minutes / 60)}시간 전`
}

/** "2026-12-30" → "2026.12.30" */
export function dottedDate(date: string): string {
  return date.slice(0, 10).replaceAll('-', '.')
}
