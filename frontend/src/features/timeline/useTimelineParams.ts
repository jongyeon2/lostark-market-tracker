import { useSearchParams } from 'react-router-dom'

import { addDays, kstDateOf } from '@/lib/formatKst'

export const PRESET_DAYS = [7, 30, 90] as const
const DEFAULT_DAYS = 30
/** 시세가 있는 가장 이른 날. 그 앞은 고를 수 없다. */
export const FIRST_DAY = '2026-06-27'

/** 보여 줄 기간. 날짜는 한국 날짜이고 양 끝을 포함한다. */
export interface TimelineRange {
  from: string
  to: string
  /** 7일, 30일, 90일 버튼으로 골랐으면 그 날수. 날짜를 직접 골랐으면 null. */
  days: number | null
}

/*
  고른 품목과 기간을 주소에 둔다. 그래서 주소를 복사하면 같은 화면이 열린다.
    /timeline?item=12&days=90
    /timeline?item=12&from=2026-11-01&to=2026-11-30
  주소는 누구나 고칠 수 있으므로, 읽을 수 없는 값은 최근 30일로 본다.
*/
export function useTimelineParams() {
  const [params, setParams] = useSearchParams()
  const today = kstDateOf(Date.now())

  function update(changes: Record<string, string | null>) {
    setParams((prev) => {
      for (const [key, value] of Object.entries(changes)) {
        if (value === null) prev.delete(key)
        else prev.set(key, value)
      }
      return prev
    })
  }

  return {
    itemId: Number(params.get('item')) || null,
    range: readRange(params, today),
    today,
    setItem: (id: number) => update({ item: String(id) }),
    setDays: (days: number) => update({ days: String(days), from: null, to: null }),
    setDates: (from: string, to: string) => update({ days: null, from, to }),
  }
}

function readRange(params: URLSearchParams, today: string): TimelineRange {
  const from = readDate(params.get('from'))
  const to = readDate(params.get('to'))
  if (from !== null && to !== null && from <= to && from <= today && to >= FIRST_DAY) {
    return { from: from > FIRST_DAY ? from : FIRST_DAY, to: to < today ? to : today, days: null }
  }
  const days = PRESET_DAYS.find((n) => String(n) === params.get('days')) ?? DEFAULT_DAYS
  return { from: addDays(today, -days), to: today, days }
}

/** 예전 주소는 날짜 대신 시각(2026-11-01T00:00:00.000Z)을 담고 있어 둘 다 읽는다. */
function readDate(value: string | null): string | null {
  const time = value === null ? NaN : Date.parse(value)
  return Number.isNaN(time) ? null : kstDateOf(time)
}
