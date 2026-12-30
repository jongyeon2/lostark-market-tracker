import type { TrackedItem } from '@/lib/schemas'

/*
  품목의 분류. 홈의 분류 버튼과 타임라인의 품목 고르기가 함께 쓴다. 각인서는 역할(roleGroup)로, 재료는
  itemGroup으로 나눈다. 여기에 없는 itemGroup은 어느 분류에도 들어가지 않아 목록에 보이지 않는다.
*/

interface CategoryDef {
  id: string
  label: string
  match: (item: TrackedItem) => boolean
}

// 재료의 분류 이름은 서버의 catalog/watchlist.yml에 적힌 group과 같아야 한다. 새 group을 만들면 여기에도 더한다.
const MATERIAL_GROUPS = ['성장재료', '보석', '주문서', '생활재료', '아크그리드젬'] as const

// 정해진 표시 순서: 각인서(딜러→서포터) → 재료(성장재료→보석→주문서→생활재료→아크그리드젬).
const CATEGORY_DEFS: readonly CategoryDef[] = [
  { id: 'dealer', label: '딜러 각인', match: (i) => i.roleGroup === 'DEALER' },
  { id: 'support', label: '서포터 각인', match: (i) => i.roleGroup === 'SUPPORT' },
  ...MATERIAL_GROUPS.map(
    (g): CategoryDef => ({ id: `mat-${g}`, label: g, match: (i) => i.itemGroup === g }),
  ),
]

/** 화면에 보여 줄 분류와 그 분류의 품목 수. */
export interface Category {
  id: string
  label: string
  count: number
}

/*
  품목이 하나라도 있는 분류를 정해진 순서로 돌려준다. 빈 분류는 눌러도 볼 것이 없으므로 뺀다.
*/
export function deriveCategories(items: readonly TrackedItem[]): Category[] {
  return CATEGORY_DEFS.map(({ id, label, match }) => ({
    id,
    label,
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
