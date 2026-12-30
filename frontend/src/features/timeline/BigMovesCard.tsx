import { ChangeRate } from '@/features/_shared/ChangeRate'
import { koreanDate } from '@/lib/dateText'

import { formatGold, type BigMove } from './dailyPrices'

/** 전날보다 평균 거래가가 크게 바뀐 날. moves가 null이면 비교할 가격이 아직 없는 것이다. */
export function BigMovesCard({ moves }: { moves: BigMove[] | null }) {
  return (
    <section className="bg-card rounded-2xl border p-5 lg:p-6">
      <h2 className="text-lg font-bold">가격이 크게 움직인 날</h2>
      {moves === null || moves.length === 0 ? (
        <p className="text-muted-foreground mt-4 text-sm break-keep">
          {moves === null ? '아직 전날과 비교할 가격이 없어요.' : '이 기간에는 하루에 5% 넘게 움직인 날이 없어요.'}
        </p>
      ) : (
        <ul className="mt-2">
          {moves.map((move) => (
            <li key={move.day} className="flex min-h-12 items-center gap-3 py-1 sm:gap-5">
              <span className="shrink-0 font-medium tabular-nums">{koreanDate(move.day)}</span>
              <span className="text-muted-foreground flex-1 text-sm tabular-nums sm:text-base">
                {formatGold(move.before)} <span aria-hidden="true">→</span>
                <span className="sr-only">에서</span> {formatGold(move.after)}
              </span>
              <ChangeRate rate={move.rate} className="font-semibold" />
            </li>
          ))}
        </ul>
      )}
      {moves !== null && moves.length > 0 && (
        <p className="text-muted-foreground mt-3 text-sm break-keep">하루 전의 평균 거래가와 비교했어요.</p>
      )}
    </section>
  )
}
