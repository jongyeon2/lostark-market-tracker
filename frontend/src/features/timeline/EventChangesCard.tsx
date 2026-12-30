import { useState } from 'react'

import { ChangeRate } from '@/features/_shared/ChangeRate'
import { koreanDate } from '@/lib/dateText'

import type { EventChange } from './dailyPrices'

const FIRST_ROWS = 3

/** 기간 안의 이벤트마다 그날과 7일 뒤의 등락. */
export function EventChangesCard({ changes }: { changes: EventChange[] }) {
  const [expanded, setExpanded] = useState(false)
  const visible = expanded ? changes : changes.slice(0, FIRST_ROWS)
  return (
    <section className="bg-card rounded-2xl border p-5 lg:p-6">
      <h2 className="text-lg font-bold">이벤트 전후 변화</h2>
      {changes.length === 0 ? (
        <p className="text-muted-foreground mt-4 text-sm break-keep">이 기간에는 비교할 이벤트가 없어요.</p>
      ) : (
        <>
          <table className="mt-2 w-full">
            <thead className="text-muted-foreground text-sm">
              <tr>
                <th scope="col" className="text-left font-normal">
                  <span className="sr-only">이벤트</span>
                </th>
                <th scope="col" className="w-18 text-right font-normal sm:w-20">당일</th>
                <th scope="col" className="w-18 text-right font-normal sm:w-20">7일 뒤</th>
              </tr>
            </thead>
            <tbody>
              {visible.map(({ event, day, sameDay, weekLater }) => (
                <tr key={`${event.occurredAt}-${event.title}`}>
                  <th scope="row" className="h-12 py-1 text-left font-medium">
                    <span className="flex flex-wrap gap-x-4">
                      <span className="tabular-nums">{koreanDate(day)}</span>
                      <span className="font-semibold break-keep">{event.title}</span>
                    </span>
                  </th>
                  <td className="text-right">
                    <ChangeRate rate={sameDay} className="font-semibold" />
                  </td>
                  <td className="text-right">
                    {weekLater === 'pending' ? (
                      <span className="text-muted-foreground text-sm">집계 전</span>
                    ) : (
                      <ChangeRate rate={weekLater} className="font-semibold" />
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {changes.length > FIRST_ROWS && (
            <button
              type="button"
              aria-expanded={expanded}
              onClick={() => setExpanded(!expanded)}
              className="hover:bg-muted focus-visible:ring-ring mt-1 h-10 w-full rounded-xl text-sm font-semibold transition-colors focus-visible:ring-2 focus-visible:outline-none"
            >
              {expanded ? '접기' : `${changes.length}개 모두 보기`}
            </button>
          )}
          <p className="text-muted-foreground mt-3 text-sm break-keep">
            이벤트 전날의 평균 거래가와 비교했어요. 이벤트 때문에 바뀌었다는 뜻은 아니에요.
          </p>
        </>
      )}
    </section>
  )
}
