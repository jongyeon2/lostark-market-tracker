// 공지, 쿠폰, 일별 시세의 날짜는 이미 한국 날짜라서 시간대를 바꾸지 않고 글자를 잘라 쓴다.

/** "2026-12-29T16:00:41" → "12.29" */
export function shortDate(iso: string): string {
  return iso.slice(5, 10).replace('-', '.')
}

/** "2027-01-04T06:00:00" → "1월 4일" */
export function koreanDate(iso: string): string {
  return `${Number(iso.slice(5, 7))}월 ${Number(iso.slice(8, 10))}일`
}
