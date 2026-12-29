import { HealthCard } from '@/features/dashboard/HealthCard'

/*
  API 상태 구역(D-08, ADMINUI-05). 이미 있는 독립형 <HealthCard/>를 그대로 쓴다(GET
  /api/health/collection. 관리자 비밀값도 props도 백엔드 변경도 없다). HealthCard 자체가 'API
  상태'라는 제목의 Card다. 예전의 바깥 래퍼 Card(중복된 구역 제목)는 구역>카드 중첩을 없애려고
  제거해, 관리자 콘솔에는 'API 상태' 카드 하나만 보인다. 백엔드는 건드리지 않는다.
*/
export function CollectionSection() {
  return <HealthCard />
}
