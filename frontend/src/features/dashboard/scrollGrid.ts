import type { TrackedItem } from '@/lib/schemas'

import type { PriceRow } from './priceRows'

/*
  마력 주입 주문서는 등급(1~5) × 부위(3) × 거래 조건(3) = 45종이다. 한 줄씩 늘어놓으면 비교하기 어려워서
  등급을 고르고 부위 × 거래 조건 표로 보여 준다. 등급과 부위는 "3등급 목걸이 마력 주입 주문서"라는 이름에서 읽는다.
*/
export const SCROLL_CATEGORY_ID = 'mat-주문서'
export const SCROLL_PARTS = ['목걸이', '귀걸이', '반지'] as const
export const SCROLL_TRADE_COUNTS = [0, 1, 2] as const

export type ScrollPart = (typeof SCROLL_PARTS)[number]

export function parseScroll(item: Pick<TrackedItem, 'displayName'>): { grade: number; part: ScrollPart } | null {
  const match = item.displayName.match(/^(\d+)등급 (목걸이|귀걸이|반지) /)
  return match ? { grade: Number(match[1]), part: match[2] as ScrollPart } : null
}

/** 표에 놓이는 순서(부위, 거래 조건)대로 한 등급의 주문서만 고른다. */
export function scrollsOfGrade(rows: readonly PriceRow[], grade: number): PriceRow[] {
  return SCROLL_PARTS.flatMap((part) =>
    SCROLL_TRADE_COUNTS.flatMap((count) => rows.find((r) => isCell(r, grade, part, count)) ?? []),
  )
}

export function isCell(row: PriceRow, grade: number, part: ScrollPart, tradeCount: number): boolean {
  const scroll = parseScroll(row.item)
  return scroll?.grade === grade && scroll.part === part && row.item.tradeRemainCount === tradeCount
}

/*
  모든 주문서가 표의 칸에 들어가는지. 게임에서 이름이나 거래 조건이 바뀌면 칸을 못 찾은 주문서가 조용히 빠지므로,
  하나라도 맞지 않으면 표 대신 한 줄씩 보여 준다.
*/
export function fitsGrid(rows: readonly PriceRow[]): boolean {
  return rows.every(
    ({ item }) => parseScroll(item) !== null && SCROLL_TRADE_COUNTS.some((count) => count === item.tradeRemainCount),
  )
}

export function scrollGrades(rows: readonly PriceRow[]): number[] {
  const grades = rows.flatMap((r) => parseScroll(r.item)?.grade ?? [])
  return [...new Set(grades)].sort((a, b) => a - b)
}

/** 처음 보여 줄 등급: 빈칸이 없는 첫 등급. 1등급은 매물이 드물어 빈칸이 많다. */
export function defaultGrade(rows: readonly PriceRow[]): number | null {
  const grades = scrollGrades(rows)
  return grades.find((g) => scrollsOfGrade(rows, g).every((r) => r.price !== null)) ?? grades[0] ?? null
}
