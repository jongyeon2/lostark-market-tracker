import type { PriceSummary } from '@/lib/schemas'

/** 그래프의 첫 값보다 올랐으면 빨강, 내렸으면 파랑. 24시간 등락과 방향이 다를 수 있다(일주일 기준이므로). */
export function trendColor(price: PriceSummary): string {
  const first = price.trend[0].minPrice
  if (price.minPrice > first) return 'var(--change-up)'
  if (price.minPrice < first) return 'var(--change-down)'
  return 'var(--change-flat)'
}
