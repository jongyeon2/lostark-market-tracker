import type { TrackedItem } from '@/lib/schemas'

/*
  앱 카테고리 분류의 단일 출처(_shared/roleGroup.ts와 같은 방식)(Phase 23, UX-01). 리프는 각인서 /
  재료 그룹으로 묶이고, 각 리프는 이미 로드된 품목 목록을 거르는 조건이다. 각인서 리프는
  roleGroup(DEALER/SUPPORT)으로, 재료 리프는 재료
  itemGroup(성장재료/보석/주문서/생활재료/아크그리드젬)으로 나눈다. roleGroup=null이거나 모르는
  itemGroup인 품목은 어느 리프에도 걸리지 않는다. 예전 대시보드가 조용히 제외하던 것과 같다(선별
  목록에는 그런 품목이 없다). 순수 함수만 있다: 조회도 React도 없다.

  🔑 _shared에 있는 이유는 이제 두 화면이 읽기 때문이다(quick-260723-jx1, quick-260811): 대시보드의
  CategoryNav와 타임라인의 카테고리 트리. 예전에는 features/dashboard/에 있었는데, 그것을
  features/timeline/에서 import하면 이 코드베이스가 ItemSelect 때 이미 정한 계층 규칙을 깨게
  된다(D-07: '_shared로 빼서 계층 의존이 impact→timeline으로 흐르지 않게 한다').
*/

export type CategoryGroup = '각인서' | '재료'

interface CategoryDef {
  id: string
  label: string
  group: CategoryGroup
  match: (item: TrackedItem) => boolean
}

/*
  재료 leaf 라벨 = item_group 값 그대로(출처: 백엔드의 catalog/watchlist.yml).
  2부(2026-12-23): 1부 재련 그룹(재련재료/상급재련/재련보조)은 V10으로 비활성화돼 목록에 오지 않는다 → 2부 그룹으로 교체.
  보석은 2부에 거래소 일반 품목(TrackedItem)이 되어 여기 재료 leaf로 들어온다(1부 경매장 /api/gems 경로는 제거됨).
  화면 구성 개편은 리뉴얼 UI 단계에서.
*/
const MATERIAL_GROUPS = ['성장재료', '보석', '주문서', '생활재료', '아크그리드젬'] as const

// 정해진 표시 순서: 각인서(딜러→서포터) → 재료(성장재료→보석→주문서→생활재료→아크그리드젬).
const CATEGORY_DEFS: readonly CategoryDef[] = [
  { id: 'dealer', label: '딜러 각인', group: '각인서', match: (i) => i.roleGroup === 'DEALER' },
  { id: 'support', label: '서포터 각인', group: '각인서', match: (i) => i.roleGroup === 'SUPPORT' },
  ...MATERIAL_GROUPS.map(
    (g): CategoryDef => ({ id: `mat-${g}`, label: g, group: '재료', match: (i) => i.itemGroup === g }),
  ),
]

/**
 * 파생된 카테고리: 정의 + 현재 데이터에서 해당하는 품목 수.
 * 그룹 헤더가 없는 리프(타임라인의 기타)는 {@link Category.group}이 null이다.
 */
export interface Category {
  id: string
  label: string
  group: CategoryGroup | null
  count: number
}

/*
  비어 있지 않은 리프를 정해진 순서로, 품목 수와 함께 반환한다. 빈 리프는 빼서 아직 채워지지 않은
  구분이 죽은 탭으로 보이지 않게 한다. 따라서 리프가 모두 빈 그룹도 사라진다(메뉴는 이 목록만
  읽는다).
*/
export function deriveCategories(items: readonly TrackedItem[]): Category[] {
  return CATEGORY_DEFS.map(({ id, label, group, match }) => ({
    id,
    label,
    group,
    count: items.filter(match).length,
  })).filter((c) => c.count > 0)
}

/** 선택한 리프에 속한 품목(모르는 id면 빈 배열). */
export function filterByCategory(items: readonly TrackedItem[], id: string): TrackedItem[] {
  const def = CATEGORY_DEFS.find((d) => d.id === id)
  return def ? items.filter(def.match) : []
}

/** 비어 있지 않은 첫 리프의 id. 기본·대체 선택 값이며, 아직 데이터가 없으면 null. */
export function firstCategoryId(categories: readonly Category[]): string | null {
  return categories[0]?.id ?? null
}

/*
  구성원이 아이콘 하나를 공유하는 그룹. 실제 게임 아이콘이 그룹 전체를 대표할 수 있다. 각인서만
  해당한다: 유물 각인서 20종이 모두 같은 use_9_25.png를 쓴다(각인마다 다른 그림이 아니라 등급
  그림이다). 그래서 "각인서 아이콘"으로 읽힌다. 재료 그룹은 모두 반대다. 재료마다 아이콘이 달라
  어느 하나가 나머지를 대표할 수 없으므로, 재료에는 그려 넣은 글리프(CategoryNav의 Hammer)를 쓴다.
*/
const ICONIC_GROUPS: readonly CategoryGroup[] = ['각인서']

/**
 * 그룹 헤더를 대표하는 게임 아이콘. 대표할 수 있는 구성원이 없으면 null.
 * CDN URL을 하드코딩하지 않고 로드된 데이터(첫 구성원의 iconUrl)에서 구하므로, 게임 아이콘이 바뀌면
 * 시드를 따라 자동으로 바뀐다.
 */
export function groupIconUrl(
  items: readonly TrackedItem[],
  group: CategoryGroup,
): string | null {
  if (!ICONIC_GROUPS.includes(group)) return null
  const defs = CATEGORY_DEFS.filter((d) => d.group === group)
  return items.find((i) => defs.some((d) => d.match(i)))?.iconUrl ?? null
}
