import { useId, useState } from 'react'
import { Check } from 'lucide-react'

import type { MarketSearchItem } from '@/lib/schemas'
import { cn } from '@/lib/utils'

import { GoldPrice } from './GoldPrice'
import { gradeTextClass } from './grades'

/** 수집품 한 줄. 줄 어디를 눌러도 체크된다. 가격은 1개 가격이다. */
export function TomeRow({
  item,
  collected,
  onChange,
}: {
  item: MarketSearchItem
  collected: boolean
  onChange: (collected: boolean) => void
}) {
  // 체크박스로 옮겨 가면 이름에 이어 등급과 가격도 읽어 준다.
  const gradeId = useId()
  const priceId = useId()
  return (
    <li>
      <label
        className={cn(
          'has-focus-visible:ring-ring flex min-h-19 cursor-pointer items-center gap-3 rounded-2xl border px-4 py-3 transition-colors has-focus-visible:ring-2',
          collected ? 'bg-selected border-transparent' : 'bg-card hover:bg-muted',
        )}
      >
        <span className="relative flex size-6 shrink-0">
          <input
            type="checkbox"
            aria-label={`${item.name} 모음`}
            aria-describedby={`${gradeId} ${priceId}`}
            checked={collected}
            onChange={(e) => onChange(e.target.checked)}
            className="border-muted-foreground checked:border-primary checked:bg-primary size-full cursor-pointer appearance-none rounded-lg border-2 outline-none"
          />
          {collected && (
            <Check className="text-primary-foreground pointer-events-none absolute inset-1 size-4" strokeWidth={3.5} aria-hidden="true" />
          )}
        </span>
        <Picture iconUrl={item.iconUrl} />
        <span className="min-w-0 flex-1">
          <span className="block font-medium break-keep">{item.name}</span>
          <span id={gradeId} className={cn('text-sm font-semibold', gradeTextClass(item.grade))}>{item.grade}</span>
        </span>
        <span id={priceId} className="flex shrink-0 flex-col items-end">
          {item.currentMinPrice === null ? (
            <span className="text-sm font-semibold">매물 없음</span>
          ) : (
            <GoldPrice value={item.currentMinPrice} />
          )}
          <span className="text-muted-foreground text-sm tabular-nums">
            {/* 거래소는 최근 거래가 없으면 0을 보낸다. */}
            {item.recentPrice ? `최근 ${item.recentPrice.toLocaleString('ko-KR')}` : '최근 거래 없음'}
          </span>
        </span>
      </label>
    </li>
  )
}

function Picture({ iconUrl }: { iconUrl: string }) {
  const [failed, setFailed] = useState(false)
  return (
    <span className="bg-muted flex size-10 shrink-0 overflow-hidden rounded-lg">
      {!failed && (
        <img src={iconUrl} alt="" loading="lazy" className="size-full object-contain" onError={() => setFailed(true)} />
      )}
    </span>
  )
}
