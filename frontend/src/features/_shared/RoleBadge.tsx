import { Badge } from '@/components/ui/badge'
import { cn } from '@/lib/utils'
import { ROLE_LABEL, type RoleGroup } from '@/features/_shared/roleGroup'

/*
  RoleBadge: 품목의 역할 구분을 단색 알약으로 보여준다(역할색 배경 + 흰 텍스트 + 한글 라벨).
  StatusBadge의 선례를 따라 className으로 Badge cva를 덮으므로(tailwind-merge가 bg/text를 이기게
  한다) ui/badge.tsx는 한 줄도 바뀌지 않는다(D-03). 색만 단독으로 쓰지 않고 항상 한글 라벨을 함께
  보여준다. roleGroup === null이면 아무것도 그리지 않는다(그 품목에 배지가 없을 뿐이다).
*/

const ROLE_BG: Record<RoleGroup, string> = {
  DEALER: 'bg-role-dealer',
  SUPPORT: 'bg-role-support',
  MATERIAL: 'bg-role-material',
}

export function RoleBadge({ roleGroup }: { roleGroup: RoleGroup | null }) {
  if (roleGroup == null) return null

  // Badge의 rounded-full / px-2 / py-0.5는 물려받고 색과 글자 모양만 바꾼다.
  return (
    <Badge className={cn(ROLE_BG[roleGroup], 'text-white text-sm font-semibold')}>
      {ROLE_LABEL[roleGroup]}
    </Badge>
  )
}
