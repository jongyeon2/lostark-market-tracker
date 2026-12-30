import { useState } from 'react'

import { cn } from '@/lib/utils'

import { classIconUrl, type ClassEntry, type ClassGroup } from './classes'
import { useActiveInView } from './useActiveInView'

/*
  직업 고르기: 직업군 탭 → 직업.

  탭을 누르면 그 직업군의 직업만 보여 주고 아래 목록은 그대로 둔다. 직업군을 둘러볼 때마다 목록을 새로 받으면
  수집과 함께 쓰는 거래소 호출 횟수를 써 버린다.
*/
export function ClassPicker({
  groups,
  selected,
  onSelect,
}: {
  groups: readonly ClassGroup[]
  selected: string
  onSelect: (name: string) => void
}) {
  // 둘러보려고 연 직업군. 고른 직업이 바뀌면(뒤로 가기 포함) 비워서, 그 직업이 있는 탭이 열리게 한다.
  const [browsing, setBrowsing] = useState<string | null>(null)
  const [seen, setSeen] = useState(selected)
  if (selected !== seen) {
    setSeen(selected)
    setBrowsing(null)
  }
  const group =
    groups.find((g) => g.label === browsing) ?? groups.find((g) => g.classes.some((c) => c.name === selected)) ?? groups[0]
  const tabsRef = useActiveInView(group.label)

  return (
    <div className="bg-card rounded-2xl border p-3 md:p-4">
      <div
        ref={tabsRef}
        role="group"
        aria-label="직업군"
        className="relative flex overflow-x-auto shadow-[inset_0_-1px_var(--border)] [scrollbar-width:none]"
      >
        {groups.map((g) => {
          const active = g === group
          return (
            <button
              key={g.label}
              type="button"
              aria-pressed={active}
              onClick={() => setBrowsing(g.label)}
              className={cn(
                'focus-visible:ring-ring h-12 shrink-0 rounded-t-lg border-b-3 px-4 font-semibold whitespace-nowrap transition-colors focus-visible:ring-2 focus-visible:outline-none focus-visible:ring-inset',
                active ? 'border-primary text-primary' : 'text-muted-foreground hover:text-foreground border-transparent',
              )}
            >
              {g.label}
            </button>
          )
        })}
      </div>
      <div role="group" aria-label={`${group.label} 직업`} className="mt-3 grid grid-cols-2 gap-2 sm:grid-cols-3 md:mt-4 xl:grid-cols-6">
        {group.classes.map((entry) => (
          <ClassButton key={entry.name} entry={entry} active={entry.name === selected} onSelect={onSelect} />
        ))}
      </div>
    </div>
  )
}

function ClassButton({
  entry,
  active,
  onSelect,
}: {
  entry: ClassEntry
  active: boolean
  onSelect: (name: string) => void
}) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={() => onSelect(entry.name)}
      className={cn(
        'focus-visible:ring-ring flex h-12 items-center gap-2 rounded-xl border-2 px-2.5 text-left font-semibold whitespace-nowrap transition-colors focus-visible:ring-2 focus-visible:outline-none md:h-14 md:gap-3 md:px-4',
        active ? 'border-primary bg-selected text-primary' : 'hover:bg-muted',
      )}
    >
      <ClassIcon iconSlug={entry.iconSlug} />
      {entry.name}
    </button>
  )
}

/*
  공식 사이트의 직업 아이콘. 받지 못하거나 아직 모르는 새 직업이면 자리만 비워 둔다. 이름으로 고를 수 있다.

  원본은 한 가지 색이지만 직업마다 검정과 흰색이 섞여 있다. 모두 검정으로 맞추고(brightness-0), 다크 모드에서는
  뒤집어(invert) 밝게 한다.
*/
function ClassIcon({ iconSlug }: { iconSlug: string | null }) {
  const [failed, setFailed] = useState(false)
  return (
    <span className="flex size-7 shrink-0 md:size-8">
      {iconSlug !== null && !failed && (
        <img
          src={classIconUrl(iconSlug)}
          alt=""
          className="size-full object-contain brightness-0 dark:invert"
          onError={() => setFailed(true)}
        />
      )}
    </span>
  )
}
