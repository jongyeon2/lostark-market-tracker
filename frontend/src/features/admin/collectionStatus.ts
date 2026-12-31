import { koreanDate } from '@/lib/dateText'
import { formatKstShort, kstDateOf, toEpochMs } from '@/lib/formatKst'
import type { CollectionRun } from '@/lib/schemas'

const MINUTE = 60 * 1000
const HOUR = 60 * MINUTE

/** 수집 간격(application.yml의 collection.fixed-delay-ms). */
const INTERVAL = 10 * MINUTE

/** 두 번 연달아 거르면 멈춘 것으로 본다. 배포할 때는 한 번쯤 늦어질 수 있다. */
const STOPPED_AFTER = 25 * MINUTE

export type RunState = 'ok' | 'gap' | 'partial' | 'failed'

/** 24시간 기록의 막대 하나. 수집 한 번이거나, 휴대폰에서는 한 시간을 묶은 것이다. */
export type HistoryBar = { at: number; state: RunState; text: string }

function runState(run: CollectionRun): RunState {
  if (run.failed === 0) return 'ok'
  return run.succeeded === 0 ? 'failed' : 'partial'
}

/**
 * 최근 24시간의 막대. 수집마다 하나씩 그리고, 다음 수집까지 간격이 벌어진 곳에는 빠진 횟수만큼 "기록 없음"을 넣는다.
 *
 * 10분씩 144칸으로 나누지 않는 이유: 수집은 앞 수집이 끝나고 10분 뒤에 시작하므로 조금씩 늦어진다. 칸으로 나누면 제때
 * 수집했는데도 빈칸이 생긴다.
 */
export function historyBars(runs: CollectionRun[], now: number): HistoryBar[] {
  const bars: HistoryBar[] = []
  let last = now - 24 * HOUR
  const addGapUntil = (at: number) => {
    const missed = Math.round((at - last) / INTERVAL) - 1
    for (let i = 1; i <= missed; i++) {
      const missedAt = last + i * INTERVAL
      bars.push({ at: missedAt, state: 'gap', text: `${formatKstShort(missedAt)}, 수집 기록이 없어요` })
    }
  }
  for (const run of runs) {
    const at = toEpochMs(run.startedAt)
    addGapUntil(at)
    bars.push({
      at,
      state: runState(run),
      text: `${formatKstShort(at)}, 성공 ${run.succeeded} · 매물 없음 ${run.noListing} · 실패 ${run.failed}`,
    })
    last = at
  }
  addGapUntil(now)
  return bars
}

export const STATE_LABELS: Record<RunState, string> = {
  ok: '정상',
  partial: '일부 실패',
  failed: '전부 실패',
  gap: '기록 없음',
}

export function countByState(bars: HistoryBar[]): Record<RunState, number> {
  const counts: Record<RunState, number> = { ok: 0, partial: 0, failed: 0, gap: 0 }
  for (const bar of bars) counts[bar.state]++
  return counts
}

/** 휴대폰은 폭이 좁아 한 시간을 막대 하나로 묶는다. 그 시간에 가장 나빴던 상태의 색을 쓴다. */
export function hourlyBars(bars: HistoryBar[]): HistoryBar[] {
  const byHour = new Map<number, HistoryBar[]>()
  for (const bar of bars) {
    const hour = Math.floor(bar.at / HOUR) * HOUR // 한국과 UTC는 정확히 9시간 차이라 시가 바뀌는 순간이 같다
    byHour.set(hour, [...(byHour.get(hour) ?? []), bar])
  }
  return [...byHour.entries()].map(([at, inHour]) => {
    const counts = countByState(inHour)
    const worst = (['failed', 'partial', 'gap', 'ok'] as const).find((state) => counts[state] > 0) ?? 'ok'
    const parts = (['ok', 'partial', 'failed', 'gap'] as const)
      .filter((state) => counts[state] > 0)
      .map((state) => `${STATE_LABELS[state]} ${counts[state]}번`)
    const hour = Number(formatKstShort(at).slice(-5, -3))
    return { at, state: worst, text: `${koreanDate(kstDateOf(at))} ${hour}시, ${parts.join(' · ')}` }
  })
}

export type CollectionNow = {
  state: 'ok' | 'partial' | 'failed' | 'stopped'
  /** 가장 최근 수집. 24시간 안에 하나도 없으면 undefined. */
  last: CollectionRun | undefined
  /** 실패가 이어지고 있으면 처음 실패한 시각. 24시간 내내 실패해 언제부터인지 모르면 null. */
  failingSince: number | null
}

export function collectionNow(runs: CollectionRun[], now: number): CollectionNow {
  const last = runs.at(-1)
  if (last === undefined || now - toEpochMs(last.startedAt) > STOPPED_AFTER) {
    return { state: 'stopped', last, failingSince: null }
  }
  if (last.failed === 0) return { state: 'ok', last, failingSince: null }
  const lastFine = runs.map((run) => run.failed === 0).lastIndexOf(true)
  return {
    state: last.succeeded === 0 ? 'failed' : 'partial',
    last,
    failingSince: lastFine === -1 ? null : toEpochMs(runs[lastFine + 1].startedAt),
  }
}
