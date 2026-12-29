import type { PricePoint } from '@/lib/schemas'

// UTC 시점의 KST 달력 날짜(YYYY-MM-DD). en-CA는 YYYY-MM-DD 순서를 바로 준다.
// 스냅샷이 속한 날은 UTC 날짜가 아니라 KST 날짜다. 그래서 버킷이 한국 게임의 하루와 맞는다(9시간
// 어긋남 방지 원칙, Phase-7 D-09. RangeControls와 같은 관례).
const kstDate = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Seoul' })

interface DayAccumulator {
  weightedSum: number
  weight: number
}

/**
 * 품목의 기간 스냅샷을 KST 달력 하루에 점 하나로 합친다. 타임라인의 "일별 평균 최저가"
 * 화면이다(quick 260630-h16). 하루 값은 그날 min_price 점들의 가중 평균이다(가중치 =
 * `sampleCount ?? 1`). 백엔드가 10분 단위 원본을 주든(sampleCount null → 가중치 1) 이미 버킷 평균을
 * 주든(`sampleCount = N`) 똑같이 동작한다.
 *
 * 버킷의 collectedAt은 그날 KST 자정을 UTC 시점으로 나타낸 값이라 9시간 어긋남이 없다(차트 위치는
 * UTC 시점이고 라벨만 KST다). 함께 넘기는 sampleCount는 그날 점의 총수이며 차트의 "N개 평균" 툴팁에
 * 쓰인다. 이벤트는 여기서 합치지 않는다. 마커는 자기 시점에 남는다. 입력이 비면 출력도 빈다.
 */
export function aggregateDailyAverage(snapshots: PricePoint[]): PricePoint[] {
  const byDay = new Map<string, DayAccumulator>()
  for (const s of snapshots) {
    const day = kstDate.format(new Date(s.collectedAt))
    const weight = s.sampleCount ?? 1
    const acc = byDay.get(day) ?? { weightedSum: 0, weight: 0 }
    acc.weightedSum += s.minPrice * weight
    acc.weight += weight
    byDay.set(day, acc)
  }

  return [...byDay.entries()]
    .map(([day, acc]) => ({
      // 그날 KST 자정의 UTC 시점. RangeControls와 같은 경계 관례다.
      collectedAt: new Date(`${day}T00:00:00+09:00`).toISOString(),
      minPrice: Math.round(acc.weightedSum / acc.weight),
      sampleCount: acc.weight,
    }))
    // ISO-8601 'Z' 문자열은 사전순 정렬이 곧 시간순이다(차트용 오름차순).
    .sort((a, b) => a.collectedAt.localeCompare(b.collectedAt))
}
