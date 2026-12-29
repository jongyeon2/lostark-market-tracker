import { useSearchParams } from 'react-router-dom'

// 타임라인 상태를 URL에 둔다(D-04). ?item=&from=&to=가 URL에 있어 딥링크와 스크린샷이 그대로
// 재현된다. Phase-7 D-04에서 미리 적어 둔 내용을 실현한 것이다. 라우터를 아는 코드는 모두 여기에
// 있어, RangeControls와 TimelineItemTree는 라우터를 모르는 제어 컴포넌트로 남는다. from/to는
// getTimeline이 바로 쓸 수 있는 ISO-8601 UTC 시점이다(백엔드 PricesController가 ISO.DATE_TIME
// OffsetDateTime으로 파싱한다).

const THIRTY_DAYS_MS = 30 * 24 * 60 * 60 * 1000

export interface TimelineParams {
  itemId: number | null
  from: string
  to: string
  setItem: (id: number) => void
  setRange: (fromIso: string, toIso: string) => void
}

export function useTimelineParams(): TimelineParams {
  const [searchParams, setSearchParams] = useSearchParams()

  const itemRaw = searchParams.get('item')
  const itemNum = itemRaw ? Number(itemRaw) : NaN
  const itemId = Number.isNaN(itemNum) ? null : itemNum

  const fromParam = searchParams.get('from')
  const toParam = searchParams.get('to')

  // D-03: URL에 from이나 to가 없으면 최근 30일을 기본값으로 쓴다. 이 기간은 시드의 8일 구간을
  // 포함하므로, 시드 데이터로 띄워도 들어가자마자 차트와 데모 마커 2개가 비어 보이지 않는다.
  // 기본값은 반환만 하고 URL에 미리 쓰지 않는다. 그냥 /timeline은 깨끗하게 남고, 직접 바꿨을 때만
  // 쓴다.
  let from: string
  let to: string
  if (fromParam && toParam) {
    from = fromParam
    to = toParam
  } else {
    const now = Date.now()
    to = new Date(now).toISOString()
    from = new Date(now - THIRTY_DAYS_MS).toISOString()
  }

  // 함수형 갱신으로 기존 params에 합치므로 item/from/to를 각각 따로 공유할 수 있다.
  const setItem = (id: number) => {
    setSearchParams((prev) => {
      prev.set('item', String(id))
      return prev
    })
  }

  const setRange = (fromIso: string, toIso: string) => {
    setSearchParams((prev) => {
      prev.set('from', fromIso)
      prev.set('to', toIso)
      return prev
    })
  }

  return { itemId, from, to, setItem, setRange }
}
