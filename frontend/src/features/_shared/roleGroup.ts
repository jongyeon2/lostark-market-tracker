import type { RoleGroup } from '@/lib/schemas'

/*
  역할 구분과 관련해 여러 화면이 함께 쓰는 것의 단일 출처(D-07, 14-02): 한글 라벨, 정해진 표시
  순서, 정렬 도우미. RoleGroup 타입 자체는 zod 계층(schemas.ts)이 소유하고, 쓰는 쪽이 역할 관련
  항목을 한 모듈에서 가져오도록 여기서 다시 export한다.
*/

export type { RoleGroup }

// 역할 구분 3종의 한글 라벨. 색만 단독으로 쓰지 않고 항상 이 라벨과 함께 보여준다.
export const ROLE_LABEL: Record<RoleGroup, string> = {
  DEALER: '딜러',
  SUPPORT: '서포터',
  MATERIAL: '재료',
}

// 표시 순서: 딜러 → 서포터 → 재료, null(모르는 구분)은 맨 뒤로 보낸다.
const ROLE_ORDER: Record<RoleGroup, number> = {
  DEALER: 0,
  SUPPORT: 1,
  MATERIAL: 2,
}
const NULL_ORDER = 3

function roleRank(role: RoleGroup | null): number {
  return role == null ? NULL_ORDER : ROLE_ORDER[role]
}

/*
  [역할 구분, 그다음 displayName(ko-KR 로케일)] 순으로 정렬한 새 배열을 반환한다. 입력은 절대
  바꾸지 않는다(D-07). roleGroup + displayName을 가진 품목이면 무엇이든 받는 제네릭이라 대시보드
  그리드와 타임라인이 같은 순서를 쓴다. roleGroup이 null이면 맨 뒤다.
*/
export function sortByRole<
  T extends { roleGroup: RoleGroup | null; displayName: string; tradeRemainCount?: number | null },
>(items: readonly T[]): T[] {
  return [...items].sort((a, b) => {
    const byRole = roleRank(a.roleGroup) - roleRank(b.roleGroup)
    if (byRole !== 0) return byRole
    const byName = a.displayName.localeCompare(b.displayName, 'ko-KR')
    if (byName !== 0) return byName
    // 같은 이름의 거래 조건별 품목(V11)은 거래 조건 순으로 — 일반 품목(null)은 이름이 겹치지 않는다.
    return (a.tradeRemainCount ?? -1) - (b.tradeRemainCount ?? -1)
  })
}
