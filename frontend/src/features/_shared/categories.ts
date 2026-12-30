import type { TrackedItem } from '@/lib/schemas'

/*
  품목의 분류. 홈의 분류 버튼과 타임라인의 품목 고르기가 함께 쓴다. 각인서는 역할(roleGroup)로, 재료는
  itemGroup으로 나눈다. 여기에 없는 itemGroup은 어느 분류에도 들어가지 않아 목록에 보이지 않는다.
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

/** 화면에 보여 줄 분류와 그 분류의 품목 수. */
export interface Category {
  id: string
  label: string
  group: CategoryGroup
  count: number
}

/*
  품목이 하나라도 있는 분류를 정해진 순서로 돌려준다. 빈 분류는 눌러도 볼 것이 없으므로 뺀다.
*/
export function deriveCategories(items: readonly TrackedItem[]): Category[] {
  return CATEGORY_DEFS.map(({ id, label, group, match }) => ({
    id,
    label,
    group,
    count: items.filter(match).length,
  })).filter((c) => c.count > 0)
}

/** 품목이 속한 분류의 id. 어느 분류에도 없으면 null. */
export function categoryIdOf(item: TrackedItem): string | null {
  return CATEGORY_DEFS.find((d) => d.match(item))?.id ?? null
}

/** 처음에 보여 줄 분류의 id. 분류가 하나도 없으면 null. */
export function firstCategoryId(categories: readonly Category[]): string | null {
  return categories[0]?.id ?? null
}
