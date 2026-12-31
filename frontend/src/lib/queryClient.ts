import { QueryClient } from '@tanstack/react-query'

/*
  마운트 / 라우트 진입 때 조회하는 D-02 정책을 담은 단일 QueryClient. 시드 데이터가 사실상
  고정이라는 전제로 정한 값이라, 창 포커스 때 다시 조회하지 않고 staleTime이 길며 폴링/주기 조회가
  없다(실시간 자동 갱신은 FE-V2-02로 미뤘다. 관리자 화면만 queries.ts의 LIVE로 1분마다 받는다). 사용자가 직접 다시 시도하는 수단은 UI-SPEC의 "다시
  불러오기" 버튼이며 쿼리의 refetch를 호출한다.
*/
export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      refetchOnWindowFocus: false,
      staleTime: 5 * 60 * 1000, // 5분. 데모 한 번 보는 동안 시드 데이터는 거의 바뀌지 않는다
      retry: 1,
    },
  },
})
