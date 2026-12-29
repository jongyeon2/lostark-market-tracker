import { Skeleton } from '@/components/ui/skeleton'

// FND-04 / D-07: 공용 로딩 상태. 스켈레톤 자리 표시 + UI-SPEC 안내 문구.
// 표시만 하고(조회 없음) 콘텐츠 영역 가운데에 놓인다.
export function LoadingState() {
  return (
    <div className="flex flex-col items-center gap-4 py-16" role="status" aria-busy="true">
      <div className="w-full max-w-md space-y-3">
        <Skeleton className="h-8 w-1/2" />
        <Skeleton className="h-20 w-full" />
        <Skeleton className="h-20 w-full" />
      </div>
      <p className="text-muted-foreground text-sm">불러오는 중…</p>
    </div>
  )
}