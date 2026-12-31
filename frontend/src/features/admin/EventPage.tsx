import { Plus } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'

import { AsyncBoundary } from '@/components/state/AsyncBoundary'
import { EVENT_MARKERS } from '@/features/_shared/eventMarkers'
import { PillButton } from '@/features/_shared/PillButton'
import { koreanDate } from '@/lib/dateText'
import { kstDateOf, toEpochMs } from '@/lib/formatKst'
import {
  useAdminEvents,
  useAutoRegistration,
  useCreateEvent,
  useDeleteEvent,
  useReplaceEvent,
} from '@/lib/queries'
import type { AdminEventRequest, EventType, GameEventResponse } from '@/lib/schemas'
import { cn } from '@/lib/utils'

import { dayAndTime, dottedDate, LOAD_ERROR, SAVE_ERROR } from './adminText'
import { DeleteButton, ROW_ACTION } from './DeleteButton'
import { EVENT_TYPES, EventForm } from './EventForm'
import { StateIcon } from './StateIcon'
import { StatusMessage, type Message } from './StatusMessage'

const PAGE_SIZE = 20

/** 서버는 매시 5분에 공지를 확인한다. 한 번 늦어지는 것까지는 정상으로 본다. */
const CHECK_LATE_AFTER = (2 * 60 + 10) * 60 * 1000

const COLUMNS = 'lg:grid-cols-[8.5rem_9rem_minmax(0,1fr)_3.5rem_14rem]'

/** 자동으로 등록된 이벤트가 맞는지 보고 고치는 화면. */
export function EventPage() {
  const query = useAdminEvents()
  const create = useCreateEvent()
  const replace = useReplaceEvent()
  const remove = useDeleteEvent()

  const [filter, setFilter] = useState<EventType | null>(null)
  const [limit, setLimit] = useState(PAGE_SIZE)
  /** 열려 있는 입력 칸. 'new'면 새로 추가하는 중이고, null이면 닫혀 있다. */
  const [editing, setEditing] = useState<GameEventResponse | 'new' | null>(null)
  const [message, setMessage] = useState<Message | null>(null)
  const formRef = useRef<HTMLDivElement>(null)

  // 좁은 화면에서는 입력 칸이 목록 위에 열리므로, 아래쪽 이벤트를 고칠 때 화면을 입력 칸으로 옮긴다.
  useEffect(() => {
    if (editing === null) return
    formRef.current?.focus({ preventScroll: true })
    formRef.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
  }, [editing])

  const events = [...(query.data ?? [])].sort((a, b) => b.occurredAt.localeCompare(a.occurredAt))
  const matching = filter === null ? events : events.filter((event) => event.eventType === filter)

  function open(target: GameEventResponse | 'new') {
    create.reset()
    replace.reset()
    setMessage(null)
    setEditing(target)
  }

  function save(body: AdminEventRequest) {
    const done = (text: string) => ({
      onSuccess: () => {
        setEditing(null)
        setMessage({ icon: 'ok', text })
      },
    })
    if (editing === 'new') create.mutate(body, done(`'${body.title}' 이벤트를 추가했어요.`))
    else if (editing !== null) replace.mutate({ id: editing.id, body }, done(`'${body.title}' 이벤트를 고쳤어요.`))
  }

  function deleteEvent(event: GameEventResponse) {
    remove.mutate(event.id, {
      onSuccess: () => {
        if (editing !== 'new' && editing?.id === event.id) setEditing(null)
        setMessage({ icon: 'ok', text: `'${event.title}' 이벤트를 지웠어요.` })
      },
      onError: () => setMessage({ icon: 'error', text: '지우지 못했어요. 잠시 후 다시 시도해 주세요.' }),
    })
  }

  return (
    <div className="space-y-5 md:space-y-6">
      <div className="flex items-center justify-between">
        <h1 className="text-2xl font-bold">이벤트</h1>
        <button type="button" onClick={() => open('new')} className={cn(ROW_ACTION, '-mr-2.5 flex items-center gap-1')}>
          <Plus aria-hidden className="size-4" />
          직접 추가
        </button>
      </div>

      <AutoRegistrationLine events={events} />
      <StatusMessage message={message} />

      <div className={cn('grid items-start gap-5 md:gap-6', editing !== null && '2xl:grid-cols-[minmax(0,1fr)_23rem]')}>
        {editing !== null && (
          <div ref={formRef} tabIndex={-1} className="scroll-mt-32 outline-none 2xl:sticky 2xl:top-20 2xl:order-last">
            <EventForm
              key={editing === 'new' ? 'new' : editing.id}
              event={editing === 'new' ? null : editing}
              saving={create.isPending || replace.isPending}
              error={create.isError || replace.isError ? SAVE_ERROR : null}
              onSave={save}
              onCancel={() => setEditing(null)}
            />
          </div>
        )}
        <div className="min-w-0">
          <div className="-mx-5 mb-4 flex gap-2 overflow-x-auto px-5 py-1 [scrollbar-width:none] md:mx-0 md:flex-wrap md:overflow-visible md:p-0">
            {[null, ...EVENT_TYPES].map((type) => (
              <PillButton
                key={type ?? 'all'}
                active={filter === type}
                onClick={() => {
                  setFilter(type)
                  setLimit(PAGE_SIZE)
                }}
                className={cn(
                  'border px-4 text-sm',
                  filter === type ? 'border-primary bg-selected text-primary' : 'bg-background hover:bg-accent',
                )}
              >
                {type === null ? '전체' : EVENT_MARKERS[type].koLabel}
              </PillButton>
            ))}
          </div>
          <AsyncBoundary
            status={query.status}
            isEmpty={matching.length === 0}
            onRetry={() => void query.refetch()}
            emptyHeading="이벤트가 없어요"
            emptyBody={filter === null ? '수요일 업데이트 공지가 올라오면 자동으로 등록돼요.' : '이 종류로 등록된 이벤트가 없어요.'}
            errorMessage={LOAD_ERROR}
          >
            <section className="overflow-hidden rounded-2xl border">
              <div className={cn('text-muted-foreground hidden gap-4 px-6 py-3 text-sm lg:grid', COLUMNS)}>
                <span>날짜</span>
                <span>종류</span>
                <span>이름</span>
                <span>등록</span>
              </div>
              <ul>
                {matching.slice(0, limit).map((event) => (
                  <li
                    key={event.id}
                    className={cn(
                      'grid grid-cols-[1fr_auto] items-center gap-x-4 gap-y-1 border-t px-5 py-3 first:border-t-0 md:px-6 lg:first:border-t',
                      COLUMNS,
                      editing !== 'new' && editing?.id === event.id && 'bg-selected',
                    )}
                  >
                    <span className="text-muted-foreground whitespace-nowrap tabular-nums">{dateWithWeekday(event.occurredAt)}</span>
                    <span className="justify-self-end lg:justify-self-start">{EVENT_MARKERS[event.eventType].koLabel}</span>
                    <span className="col-span-2 font-semibold lg:col-span-1">{event.title}</span>
                    <span
                      className={cn(
                        'justify-self-start rounded-lg border px-2 py-0.5 text-sm font-medium',
                        event.sourceUrl !== null && 'bg-muted border-transparent',
                      )}
                    >
                      {event.sourceUrl !== null ? '자동' : '직접'}
                    </span>
                    <span className="-mr-2.5 flex flex-wrap items-center justify-end gap-1">
                      {event.sourceUrl !== null && (
                        <a
                          href={event.sourceUrl}
                          target="_blank"
                          rel="noreferrer"
                          className={cn(ROW_ACTION, 'inline-flex items-center font-medium')}
                        >
                          공지 보기
                        </a>
                      )}
                      <button
                        type="button"
                        aria-label={`${dottedDate(kstDateOf(event.occurredAt))} ${event.title} 수정`}
                        onClick={() => open(event)}
                        className={ROW_ACTION}
                      >
                        수정
                      </button>
                      {/* 자동으로 등록된 이벤트는 지워도 한 시간 안에 다시 등록되므로 고칠 수만 있다. */}
                      {event.sourceUrl === null && (
                        <DeleteButton
                          name={`${dottedDate(kstDateOf(event.occurredAt))} ${event.title}`}
                          onDelete={() => deleteEvent(event)}
                          disabled={remove.isPending}
                        />
                      )}
                    </span>
                  </li>
                ))}
              </ul>
              {matching.length > limit && (
                <button
                  type="button"
                  onClick={() => setLimit(limit + PAGE_SIZE)}
                  className="hover:bg-accent focus-visible:ring-ring h-12 w-full border-t focus-visible:ring-2 focus-visible:outline-none focus-visible:ring-inset"
                >
                  더 보기
                </button>
              )}
            </section>
          </AsyncBoundary>
        </div>
      </div>
    </div>
  )
}

/** 자동 등록이 살아 있는지 알려 주는 한 줄. */
function AutoRegistrationLine({ events }: { events: GameEventResponse[] }) {
  // dataUpdatedAt은 받은 내용이 그대로여도 1분마다 바뀐다. 이 값으로 비교해야 확인이 멈췄을 때 화면이 경고로 바뀐다.
  const { data, isError, dataUpdatedAt } = useAutoRegistration()
  if (data === undefined && !isError) return null

  const checkedAt = data?.lastCheckedAt == null ? null : toEpochMs(data.lastCheckedAt)
  const working = checkedAt !== null && dataUpdatedAt - checkedAt < CHECK_LATE_AFTER
  const latest = events.find((event) => event.sourceUrl !== null)

  let text: string
  if (isError) text = LOAD_ERROR
  else if (checkedAt === null) text = '아직 공지를 확인한 기록이 없어요. 매시 5분에 확인해요.'
  else if (!working) text = `공지를 읽지 못했어요. 마지막 성공: ${dayAndTime(checkedAt)}`
  else {
    text = `마지막 확인: ${dayAndTime(checkedAt)}`
    if (latest !== undefined) text += ` · 최근 등록: ${koreanDate(kstDateOf(latest.occurredAt))} ${latest.title}`
  }

  return (
    <p className="flex items-center gap-3 rounded-2xl border px-5 py-3.5">
      <StateIcon state={working && !isError ? 'ok' : 'warn'} />
      {text}
    </p>
  )
}

const weekday = new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', weekday: 'short' })

/** "2026.12.30 (수)" */
function dateWithWeekday(iso: string): string {
  return `${dottedDate(kstDateOf(iso))} (${weekday.format(new Date(iso))})`
}
