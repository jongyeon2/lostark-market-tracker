// FND-04 / D-07 / 17-01 D-05: 공용 빈 상태. UI-SPEC 제목 + 실데이터에 중립적인 본문.
// 기본 본문은 더는 seed 프로필로 기동했다고 가정하지 않는다(Phase 17 실데이터 전환). "파이프라인이
// 아직 수집 중이거나 아직 보여줄 것이 없다"로 읽히며, 프로필이나 환경 이름을 드러내지 않는다.
// 두 줄 모두 화면별로 바꿀 수 있다(기본값은 중립적인 공개 화면 문구). 관리자 콘솔(Phase 15),
// NewsPanel, 거래소 검색 화면은 구역에 맞는 heading/body를 넘긴다.
const DEFAULT_HEADING = '표시할 데이터가 아직 없어요'
const DEFAULT_BODY = '수집기가 시세를 모으는 중이거나 아직 표시할 데이터가 없습니다. 잠시 후 다시 확인해 주세요.'

export function EmptyState({
  heading = DEFAULT_HEADING,
  body = DEFAULT_BODY,
}: {
  heading?: string
  body?: string
}) {
  return (
    <div className="flex flex-col items-center gap-4 py-16 text-center">
      <h2 className="text-xl font-semibold">{heading}</h2>
      <p className="text-muted-foreground max-w-md text-base">{body}</p>
    </div>
  )
}