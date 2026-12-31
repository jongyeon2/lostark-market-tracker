export type NoticeCoupon = { code: string; startsAt: string; expiresAt: string }

// "■ '8주년감사의선물' 쿠폰 사용 안내"처럼 따옴표로 묶은 이름 바로 뒤에 "쿠폰"이 온다. 쿠폰 코드에는 띄어쓰기가 없으므로,
// 띄어쓰기가 있으면 "'내 정보' 쿠폰 등록 메뉴"처럼 다른 말을 묶은 것으로 보고 지나친다.
const QUOTED_CODE = /['‘"“「]([^'‘’"“”「」\s]{2,30})['’"”」]\s*쿠폰/
// "쿠폰 번호: ABCD-1234(계정당 1회)"
const LABELED_CODE = /쿠폰\s*(?:번호|코드)\s*[:：]\s*['‘"“]?([A-Za-z0-9가-힣-]{2,30})/
// 안내 글 없이 코드만 붙여 넣은 것. 따옴표까지 함께 복사했을 수도 있다.
const ONLY_CODE = /^\s*['‘"“「]?([A-Za-z0-9가-힣-]{2,30})['’"”」]?\s*$/
// "2026-11-06(금) ~ 2027-03-17(수) 정기점검 전 까지". 끝나는 해는 적지 않을 때도 있다.
const PERIOD =
  /(20\d{2})\s*[-./년]\s*(\d{1,2})\s*[-./월]\s*(\d{1,2})[^~\n]*~\s*(?:(20\d{2})\s*[-./년]\s*)?(\d{1,2})\s*[-./월]\s*(\d{1,2})/

/** 기간은 쿠폰 이름과 같은 줄부터 이만큼 안에서만 찾는다. 더 멀리 있는 기간은 다른 행사의 것일 수 있다. */
const PERIOD_WITHIN_LINES = 3

/** 공식 쿠폰 안내 글에서 쿠폰을 찾는다. 기간을 못 찾으면 잘못 채우지 않고 빈칸으로 둔다. */
export function findCoupons(notice: string): NoticeCoupon[] {
  const onlyCode = notice.match(ONLY_CODE)?.[1]
  if (onlyCode !== undefined) return [{ code: onlyCode, startsAt: '', expiresAt: '' }]
  const lines = notice.split('\n').filter((line) => line.trim() !== '')
  const coupons: NoticeCoupon[] = []
  lines.forEach((line, index) => {
    const code = codeIn(line)
    if (code === undefined) return
    const period = periodIn(lines.slice(index, index + PERIOD_WITHIN_LINES), code)
    const known = coupons.find((coupon) => coupon.code === code)
    if (known === undefined) coupons.push({ code, ...period })
    // 인사말에 이름이 먼저 나오고 기간은 아래에서 이름과 함께 다시 나오는 글도 있을 수 있다.
    else if (known.expiresAt === '') Object.assign(known, period)
  })
  return coupons
}

function codeIn(line: string): string | undefined {
  return (line.match(QUOTED_CODE) ?? line.match(LABELED_CODE))?.[1]
}

function periodIn(lines: string[], code: string): Pick<NoticeCoupon, 'startsAt' | 'expiresAt'> {
  for (const line of lines) {
    // 다음 쿠폰이 나오면 그 아래의 기간은 다음 쿠폰의 것이다.
    if ((codeIn(line) ?? code) !== code) break
    const period = line.match(PERIOD)
    if (period === null) continue
    const [, startYear, startMonth, startDay, endYear, endMonth, endDay] = period
    const startsAt = isoDate(startYear, startMonth, startDay)
    let expiresAt = isoDate(endYear ?? startYear, endMonth, endDay)
    // "2026-12-20 ~ 1/20"처럼 해를 넘기는 기간
    if (endYear === undefined && expiresAt < startsAt) {
      expiresAt = isoDate(String(Number(startYear) + 1), endMonth, endDay)
    }
    if (isDate(startsAt) && isDate(expiresAt)) return { startsAt, expiresAt }
  }
  return { startsAt: '', expiresAt: '' }
}

function isoDate(year: string, month: string, day: string): string {
  return `${year}-${month.padStart(2, '0')}-${day.padStart(2, '0')}`
}

/** 실제로 있는 날짜인지. "2026-11-31"은 12월 1일로 읽히므로, 다시 글자로 바꿔 같은지 본다. */
function isDate(date: string): boolean {
  const time = Date.parse(`${date}T00:00:00Z`)
  return !Number.isNaN(time) && new Date(time).toISOString().startsWith(date)
}
