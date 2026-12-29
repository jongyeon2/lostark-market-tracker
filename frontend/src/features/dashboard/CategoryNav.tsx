import { Hammer } from 'lucide-react'

import { cn } from '@/lib/utils'
import type { TrackedItem } from '@/lib/schemas'

import {
  groupIconUrl,
  type Category,
  type CategoryGroup,
} from '@/features/_shared/categories'

/*
  CategoryNav: 대시보드의 카테고리 필터(Phase 23, UX-01/UX-02). 상태가 없다. 파생된 카테고리를
  그리고 선택을 onSelect로 알리며, 선택 상태는 DashboardPage가 가진다. 컴포넌트 하나가 반응형으로
  두 모습을 가진다: lg 이상에서는 그룹으로 묶인 세로 메뉴, lg 미만에서는 가로로 스크롤되는 칩
  행(같은 리프, 같은 순서). 활성 상태를 색만으로 나타내지 않는다. 전용 primary 강조색에 배경 + 굵기
  + aria-current를 함께 써서 색 없이도 구분된다.
  기존 토큰(primary/muted/ring)만 쓰고 새 색이나 간격은 없다.

  데스크톱 그룹 헤더 바로 아래에는 구분선이 있다(quick-260715). 선이 없으면 그룹 라벨과 리프가
  제목과 그 항목이 아니라 같은 목록의 형제처럼 보인다.

  두 그룹 모두 아이콘이 있고, 각각 거짓 없이 쓸 수 있는 출처에서 가져온다. 각인서는 실제 게임
  아이콘을 쓰고(groupIconUrl, 20종이 모두 같은 아이콘), 재료는 공유 아이콘이 없어(재료마다 그림이
  다르다) 그려 넣은 Hammer 글리프를 쓴다. 그 대체 글리프가 GROUP_GLYPH에 있다.
*/

const GROUP_ORDER: readonly CategoryGroup[] = ['각인서', '재료']

/** 대표 게임 아이콘이 없는 그룹에 쓰는 대체 글리프. ItemIcon의 선례(Phase 14)를 따른다. */
const GROUP_GLYPH: Partial<Record<CategoryGroup, typeof Hammer>> = { 재료: Hammer }

export function CategoryNav({
  categories,
  items,
  selectedId,
  onSelect,
}: {
  categories: Category[]
  /** 로드된 품목. 그룹 헤더 아이콘을 여기서 구한다(여기서 다시 거르지 않는다). */
  items: readonly TrackedItem[]
  selectedId: string | null
  onSelect: (id: string) => void
}) {
  return (
    // sticky 고정은 이제 상위(DashboardPage 좌측 레일 래퍼)가 소유한다 — 필터와 공지 레일을 한
    // sticky 블록으로 묶어야 본문 스크롤 시 공지가 고정된 필터 "뒤로" 겹치지 않기 때문. 여기선 순수
    // 콘텐츠만 렌더한다(top-20 산정 근거는 DashboardPage 래퍼 주석 참조).
    <nav aria-label="카테고리">
      {/* 데스크톱(lg+) — 2단계 그룹 세로 nav + 그룹 없는 단독 leaf. */}
      <div className="hidden lg:block">
        <div className="space-y-4">
          {GROUP_ORDER.map((group) => {
            const leaves = categories.filter((c) => c.group === group)
            if (leaves.length === 0) return null
            const iconUrl = groupIconUrl(items, group)
            const Glyph = GROUP_GLYPH[group]
            return (
              <div key={group} className="space-y-1">
                <h2 className="border-border text-muted-foreground flex items-center gap-1.5 border-b px-2 pb-1.5 text-sm font-semibold tracking-wide">
                  {group}
                  {/* alt=""/aria-hidden: 바로 옆 그룹 라벨이 이미 아이콘의 이름을 말한다. */}
                  {iconUrl ? (
                    <img src={iconUrl} alt="" loading="lazy" className="size-4 shrink-0 rounded-sm" />
                  ) : Glyph ? (
                    <Glyph className="size-4 shrink-0" aria-hidden="true" />
                  ) : null}
                </h2>
                <ul className="space-y-0.5">
                  {leaves.map((cat) => (
                    <li key={cat.id}>
                      <NavLeaf cat={cat} active={cat.id === selectedId} onSelect={onSelect} />
                    </li>
                  ))}
                </ul>
              </div>
            )
          })}

        </div>
      </div>

      {/* 모바일(<lg) — 가로 스크롤 칩(그룹 헤더 생략, leaf만). */}
      <div className="-mx-1 flex gap-2 overflow-x-auto px-1 pb-1 lg:hidden">
        {categories.map((cat) => (
          <Chip key={cat.id} cat={cat} active={cat.id === selectedId} onSelect={onSelect} />
        ))}
      </div>
    </nav>
  )
}

function NavLeaf({
  cat,
  active,
  onSelect,
}: {
  cat: Category
  active: boolean
  onSelect: (id: string) => void
}) {
  return (
    <button
      type="button"
      aria-current={active ? 'true' : undefined}
      onClick={() => onSelect(cat.id)}
      className={cn(
        'flex w-full items-center justify-between gap-2 rounded-md border-l-2 px-2 py-1.5 text-left text-sm transition-colors',
        'focus-visible:ring-ring focus-visible:ring-2 focus-visible:outline-none',
        active
          ? 'border-primary text-primary bg-muted font-semibold'
          : 'text-foreground hover:bg-muted/60 border-transparent font-medium',
      )}
    >
      <span className="min-w-0 truncate">{cat.label}</span>
      <span className="text-muted-foreground shrink-0 text-xs font-semibold tabular-nums">
        {cat.count}
      </span>
    </button>
  )
}

function Chip({
  cat,
  active,
  onSelect,
}: {
  cat: Category
  active: boolean
  onSelect: (id: string) => void
}) {
  return (
    <button
      type="button"
      aria-current={active ? 'true' : undefined}
      onClick={() => onSelect(cat.id)}
      className={cn(
        'flex shrink-0 items-center gap-1.5 rounded-full px-3 py-1.5 text-sm font-medium whitespace-nowrap transition-colors',
        'focus-visible:ring-ring focus-visible:ring-2 focus-visible:outline-none',
        active ? 'bg-primary text-primary-foreground' : 'bg-muted text-foreground',
      )}
    >
      {cat.label}
      <span
        className={cn(
          'text-xs tabular-nums',
          active ? 'text-primary-foreground/80' : 'text-muted-foreground',
        )}
      >
        {cat.count}
      </span>
    </button>
  )
}
