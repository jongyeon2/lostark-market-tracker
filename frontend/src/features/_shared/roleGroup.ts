import type { RoleGroup } from '@/lib/schemas'

/*
  역할 구분의 한글 이름. RoleGroup 타입 자체는 schemas.ts에 있고, 쓰는 쪽이 한 파일에서 가져오도록
  여기서 다시 export한다.
*/

export type { RoleGroup }

// 역할 구분 3종의 한글 라벨. 색만 단독으로 쓰지 않고 항상 이 라벨과 함께 보여준다.
export const ROLE_LABEL: Record<RoleGroup, string> = {
  DEALER: '딜러',
  SUPPORT: '서포터',
  MATERIAL: '재료',
}
