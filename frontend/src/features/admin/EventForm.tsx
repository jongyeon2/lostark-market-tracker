import { useState } from 'react'

import { Button } from '@/components/ui/button'
import { EVENT_MARKERS } from '@/features/_shared/eventMarkers'
import { kstDateOf, kstMidnight } from '@/lib/formatKst'
import { kstLocalToUtcIso, utcIsoToKstLocal } from '@/lib/kstDatetime'
import type { AdminEventRequest, EventType, GameEventResponse } from '@/lib/schemas'

import { Field, FIELD } from './Field'

export const EVENT_TYPES = Object.keys(EVENT_MARKERS) as EventType[]

const DAY_MS = 24 * 60 * 60 * 1000
const WEDNESDAY = 3

/** 오늘까지 가장 가까운 수요일. 패치는 수요일 오전 10시에 나온다. */
function lastWednesday(): string {
  const today = kstDateOf(Date.now())
  const daysSince = (new Date(`${today}T00:00:00Z`).getUTCDay() - WEDNESDAY + 7) % 7
  return kstDateOf(kstMidnight(today) - daysSince * DAY_MS)
}

/** 이벤트 추가와 수정. 다른 이벤트를 고치기 시작하면 key가 바뀌어 입력 칸이 새로 채워진다. */
export function EventForm({
  event,
  saving,
  error,
  onSave,
  onCancel,
}: {
  /** 고칠 이벤트. 없으면 새로 추가한다. */
  event: GameEventResponse | null
  saving: boolean
  error: string | null
  onSave: (body: AdminEventRequest) => void
  onCancel: () => void
}) {
  const [initialDate, initialTime] = event === null ? [lastWednesday(), '10:00'] : utcIsoToKstLocal(event.occurredAt).split('T')
  const [eventType, setEventType] = useState<EventType>(event?.eventType ?? 'LOA_ON')
  const [title, setTitle] = useState(event?.title ?? '')
  const [date, setDate] = useState(initialDate)
  const [time, setTime] = useState(initialTime)
  const [description, setDescription] = useState(event?.description ?? '')
  const canSave = title.trim() !== '' && date !== '' && time !== '' && !saving

  return (
    <form
      className="space-y-4 rounded-2xl border p-5 md:p-6"
      onSubmit={(submitEvent) => {
        submitEvent.preventDefault()
        if (!canSave) return
        onSave({
          eventType,
          title: title.trim(),
          occurredAt: kstLocalToUtcIso(`${date}T${time}`),
          description: description.trim() || undefined,
        })
      }}
    >
      <h2 className="text-lg font-bold">{event === null ? '이벤트 추가' : '이벤트 수정'}</h2>
      <Field label="종류">
        <select className={FIELD} value={eventType} onChange={(e) => setEventType(e.target.value as EventType)}>
          {EVENT_TYPES.map((type) => (
            <option key={type} value={type}>
              {EVENT_MARKERS[type].koLabel}
            </option>
          ))}
        </select>
      </Field>
      <Field label="이름">
        <input className={FIELD} value={title} maxLength={300} onChange={(e) => setTitle(e.target.value)} />
      </Field>
      <div className="grid grid-cols-2 gap-3">
        <Field label="날짜">
          <input type="date" className={FIELD} value={date} onChange={(e) => setDate(e.target.value)} />
        </Field>
        <Field label="시각">
          <input type="time" className={FIELD} value={time} onChange={(e) => setTime(e.target.value)} />
        </Field>
      </div>
      <Field label="설명" optional>
        <textarea
          className={`${FIELD} h-20 resize-y py-2.5`}
          value={description}
          onChange={(e) => setDescription(e.target.value)}
        />
      </Field>
      {error !== null && (
        <p role="alert" className="text-destructive text-sm">
          {error}
        </p>
      )}
      <div className="flex gap-2">
        <Button type="submit" disabled={!canSave} className="h-11 flex-1 rounded-xl text-base">
          {saving ? '저장 중…' : event === null ? '이벤트 추가' : '변경 저장'}
        </Button>
        <Button
          type="button"
          variant="outline"
          disabled={saving}
          onClick={onCancel}
          className="h-11 rounded-xl px-5 text-base"
        >
          취소
        </Button>
      </div>
    </form>
  )
}
