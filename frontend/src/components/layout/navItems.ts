import { BookOpen, Clock, Shirt, TrendingUp, type LucideIcon } from 'lucide-react'

/** 헤더 메뉴와 휴대폰 탭이 함께 쓰는 화면 목록. 탭은 자리가 좁아 짧은 이름을 따로 둔다. */
export const NAV_ITEMS: readonly { to: string; label: string; shortLabel: string; Icon: LucideIcon }[] = [
  { to: '/dashboard', label: '시세', shortLabel: '시세', Icon: TrendingUp },
  { to: '/timeline', label: '품목 타임라인', shortLabel: '타임라인', Icon: Clock },
  { to: '/avatar', label: '아바타', shortLabel: '아바타', Icon: Shirt },
  { to: '/adventure', label: '모험의 서', shortLabel: '모험의 서', Icon: BookOpen },
]
