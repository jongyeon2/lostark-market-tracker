import { useState } from 'react'
import { FlaskConical, Package, ScrollText, type LucideIcon } from 'lucide-react'

import { cn } from '@/lib/utils'
import type { RoleGroup } from '@/features/_shared/roleGroup'

/*
  ItemIcon: 품목의 CDN 아이콘을 고정 px 자리에 넣고, 없으면 역할 색 글리프로 대신한다(ICON-01).
  <img>가 로드되든 실패하든(onError) 아예 없든(iconUrl == null) 자리가 똑같은 공간을 차지하므로,
  어떤 상태에서도 레이아웃이 밀리지 않는다(D-06). 실제 각인서 아이콘(20종이 같은 그림)은 그대로
  보여준다. 대체 글리프는 null/onError를 막는 용도일 뿐(D-05) 일부러 바꿔 끼우는 것이 아니다.
  lucide-react만 쓰고 외부 아이콘 라이브러리는 없다(D-02).
*/

type IconSize = 'lg' | 'md' | 'sm'

// 크기별 고정 치수: 자리 크기, <img> 고유 px, 대체 글리프 크기.
const SIZE: Record<IconSize, { slot: string; px: number; glyph: string }> = {
  lg: { slot: 'size-14', px: 56, glyph: 'size-8' },
  md: { slot: 'size-8', px: 32, glyph: 'size-5' },
  sm: { slot: 'size-5', px: 20, glyph: 'size-3' },
}

// 역할별 대체 글리프 + 타일(D-02): 각인서(딜러/서포터)=ScrollText, 재료=FlaskConical, 미상=중립
// 배경의 Package. 역할 타일은 흰 글리프를, 중립 타일은 muted 글자색을 쓴다.
type FallbackMeta = { Icon: LucideIcon; tile: string; glyphColor: string }
const FALLBACK: Record<RoleGroup | 'null', FallbackMeta> = {
  DEALER: { Icon: ScrollText, tile: 'bg-role-dealer', glyphColor: 'text-white' },
  SUPPORT: { Icon: ScrollText, tile: 'bg-role-support', glyphColor: 'text-white' },
  MATERIAL: { Icon: FlaskConical, tile: 'bg-role-material', glyphColor: 'text-white' },
  null: { Icon: Package, tile: 'bg-muted', glyphColor: 'text-muted-foreground' },
}

export function ItemIcon({
  iconUrl,
  roleGroup,
  size = 'md',
}: {
  iconUrl: string | null
  roleGroup: RoleGroup | null
  size?: IconSize
}) {
  // 한 번만 켜지는 오류 플래그: <img>가 한 번 실패하면 언마운트하고 글리프 타일을 그린다. 재시도를
  // 반복하지 않는다.
  const [errored, setErrored] = useState(false)
  const dim = SIZE[size]
  const showFallback = iconUrl == null || errored

  const slot = cn(
    'shrink-0 rounded-md overflow-hidden inline-flex items-center justify-center',
    dim.slot,
  )

  if (showFallback) {
    const fb = FALLBACK[roleGroup ?? 'null']
    const Glyph = fb.Icon
    return (
      <span className={cn(slot, fb.tile)}>
        <Glyph aria-hidden="true" className={cn(dim.glyph, fb.glyphColor)} />
      </span>
    )
  }

  return (
    <span className={slot}>
      {/* alt=""(장식용): 품목 이름이 항상 옆에 있어, alt를 넣으면 스크린 리더가 두 번 읽는다. */}
      <img
        src={iconUrl}
        width={dim.px}
        height={dim.px}
        loading="lazy"
        decoding="async"
        alt=""
        className="size-full object-cover"
        onError={() => setErrored(true)}
      />
    </span>
  )
}
