/*
  formatKst: UTC ISO-8601 → KST 변환이며 표시에만 쓴다. 백엔드의 정직한 데이터 원칙에서 이어받은
  9시간 어긋남 방지를 UI에 적용한 것이다(FND-05, D-09).

    표시 = 네이티브 Intl.DateTimeFormat({ timeZone: 'Asia/Seoul' })으로 바꾼 KST
    계산 = 원래 UTC epoch ms(toEpochMs). 차트 x축 위치와 정렬은 UTC 시점 그대로 하고, 보이는 라벨만
      KST로 표기한다.

  시점을 손으로 +9h 옮기지 않는다. 변환은 Intl이 맡는다(서머타임/경계까지 정확하다).
  외부 시간대 라이브러리는 import하지 않는다. 네이티브 Intl API가 유일한 의존성이다.
*/

const kstFormatter = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hour12: false,
})

/** UTC ISO-8601 문자열(또는 epoch ms)을 읽기 쉬운 KST 시각으로 표기한다. */
export function formatKst(value: string | number): string {
  return kstFormatter.format(new Date(value))
}

const kstShortFormatter = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  month: 'long',
  day: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** "12월 29일 22:00"처럼 연도 없이 짧게 적은 한국 시각. */
export function formatKstShort(value: string | number): string {
  return kstShortFormatter.format(new Date(value))
}

const kstDayFormatter = new Intl.DateTimeFormat('en-US', { timeZone: 'Asia/Seoul', month: '2-digit', day: '2-digit' })

/** "12.29"처럼 적은 한국 날짜. 좁은 차트의 눈금에 쓴다. */
export function formatKstDay(value: string | number): string {
  return kstDayFormatter.format(new Date(value)).replace('/', '.')
}

/**
 * 차트 x축 위치와 정렬에 쓰는 원래 UTC epoch ms. 위치 계산은 반드시 이 UTC 시점으로 해야 한다(KST로
 * 옮긴 값은 절대 쓰지 않는다). 그래야 축이 9시간 밀리지 않는다.
 */
export function toEpochMs(iso: string): number {
  return new Date(iso).getTime()
}

const DAY_MS = 24 * 60 * 60 * 1000
const kstDateFormatter = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Seoul' })

/** "2026-12-30"처럼 적은 한국 날짜. 글자 그대로 앞뒤를 비교할 수 있다. */
export function kstDateOf(value: string | number): string {
  return kstDateFormatter.format(new Date(value))
}

/** 한국 날짜가 시작되는 순간(한국 자정)의 epoch ms. */
export function kstMidnight(date: string): number {
  return Date.parse(`${date}T00:00:00+09:00`)
}

/** 한국 날짜에 며칠을 더한다. 한국은 서머타임이 없어 하루가 늘 24시간이다. */
export function addDays(date: string, days: number): string {
  return kstDateOf(kstMidnight(date) + days * DAY_MS)
}

/** 두 한국 날짜 사이의 날수. */
export function daysBetween(from: string, to: string): number {
  return Math.round((kstMidnight(to) - kstMidnight(from)) / DAY_MS)
}
