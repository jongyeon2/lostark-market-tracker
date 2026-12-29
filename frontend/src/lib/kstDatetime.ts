/*
  formatKst의 반대 방향이며 입력(쓰기) 경로에 쓴다(D-08). 관리자는 발생 시각을 네이티브
  `datetime-local` 입력에 KST 현지 시각('YYYY-MM-DDTHH:mm', 시간대 없음)으로 넣고, 백엔드
  GameEventRequest.occurredAt은 UTC OffsetDateTime이다. kstLocalToUtcIso는 KST의 +9h를 빼서 'Z'로
  끝나는 UTC ISO 문자열을 만들고, utcIsoToKstLocal은 그 반대로 수정 폼을 미리 채운다. formatKst가
  표시 쪽에서 9시간 어긋남을 막은 것처럼, 입력 쪽에서 이를 막는다. KST에는 서머타임이 없어 +9h는
  고정 상수이고 백엔드의 UTC 저장과 맞는다. 시점 변환은 여기 한 곳에서만 한다(T-1503-01).
*/
const KST_OFFSET_MS = 9 * 60 * 60 * 1000

/** 제출용: KST 현지 시각('YYYY-MM-DDTHH:mm') → UTC ISO 문자열('...Z'). */
export function kstLocalToUtcIso(local: string): string {
  const [datePart, timePart] = local.split('T')
  const [year, month, day] = datePart.split('-').map(Number)
  const [hour, minute] = timePart.split(':').map(Number)
  // KST = UTC+9 ⇒ UTC 시점은 KST 현지 시각에서 9시간을 뺀 값이다. 시가 음수가 되면 Date.UTC가
  //   알아서 맞춘다.
  return new Date(Date.UTC(year, month - 1, day, hour - 9, minute)).toISOString()
}

/** 수정 폼의 datetime-local 입력을 미리 채우는 용도: UTC ISO 문자열 → KST 'YYYY-MM-DDTHH:mm'. */
export function utcIsoToKstLocal(iso: string): string {
  const kst = new Date(new Date(iso).getTime() + KST_OFFSET_MS)
  const yyyy = kst.getUTCFullYear()
  const mm = String(kst.getUTCMonth() + 1).padStart(2, '0')
  const dd = String(kst.getUTCDate()).padStart(2, '0')
  const hh = String(kst.getUTCHours()).padStart(2, '0')
  const mi = String(kst.getUTCMinutes()).padStart(2, '0')
  return `${yyyy}-${mm}-${dd}T${hh}:${mi}`
}
