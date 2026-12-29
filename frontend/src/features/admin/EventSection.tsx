import { useState } from 'react'

import { AsyncBoundary } from '@/components/state/AsyncBoundary'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import { Textarea } from '@/components/ui/textarea'
import { formatKst } from '@/lib/formatKst'
import { kstLocalToUtcIso, utcIsoToKstLocal } from '@/lib/kstDatetime'
import { useAdminEvents, useCreateEvent, useDeleteEvent, useReplaceEvent } from '@/lib/queries'
import type { AdminEventRequest, EventType, GameEventResponse } from '@/lib/schemas'

/*
  게임 이벤트 CRUD 구역(ADMINUI-03). 위쪽 인라인 폼(D-07, 대화상자 없음)에서 생성(POST 201)과
  수정(PUT 전체 교체, 200)을 하고, 아래 목록(occurred_at 내림차순)에서 수정과 삭제를 한다. 삭제는
  인라인 2단계 확인을 거친다(D-09). 발생 시각은 KST로 입력받아 제출할 때 kstLocalToUtcIso로 UTC
  '...Z'로 바꾼다(D-08). 모든 변경은 ['admin-events']를 무효화해 다시 조회하고(D-10, 서버 상태가
  단일 출처) 성공/실패 문구를 인라인으로 보여준다. 401이면 15-02의 전역 자동 로그아웃이
  실행된다(D-03).
*/

// UI-SPEC EventType 라벨. 표시와 선택은 한국어로, 전송과 저장은 enum 값으로 한다.
const EVENT_TYPE_LABELS: Record<EventType, string> = {
  LOA_ON: '로아ON',
  MAJOR_UPDATE: '대규모 업데이트',
  SEASON_END: '시즌 종료',
  BALANCE_PATCH: '밸런스 패치',
  // v1.5(EVT-01)에서 추가
  NEW_CLASS: '신규 캐릭터 출시',
  NEW_RAID: '신규 레이드 출시',
  GENERAL_PATCH: '일반 패치',
}
const EVENT_TYPE_ORDER: EventType[] = [
  'LOA_ON',
  'MAJOR_UPDATE',
  'SEASON_END',
  'BALANCE_PATCH',
  'NEW_CLASS',
  'NEW_RAID',
  'GENERAL_PATCH',
]

const MUTATION_FAIL = '요청을 처리하지 못했어요. 잠시 후 다시 시도해 주세요.'
const CONNECTION_ERROR =
  '백엔드에 연결하지 못했어요. admin 백엔드(:8080)가 켜져 있는지 확인하고 다시 시도하세요.'

type Feedback = { kind: 'success' | 'error'; text: string }

export function EventSection() {
  const eventsQuery = useAdminEvents()
  const createEvent = useCreateEvent()
  const replaceEvent = useReplaceEvent()
  const deleteEvent = useDeleteEvent()

  const [eventType, setEventType] = useState<EventType>('LOA_ON')
  const [title, setTitle] = useState('')
  const [occurredAtKst, setOccurredAtKst] = useState('')
  const [description, setDescription] = useState('')
  const [editingId, setEditingId] = useState<number | null>(null)
  const [confirmingDeleteId, setConfirmingDeleteId] = useState<number | null>(null)
  const [feedback, setFeedback] = useState<Feedback | null>(null)

  const isEditing = editingId !== null
  const isSubmitting = createEvent.isPending || replaceEvent.isPending

  function resetForm() {
    setEventType('LOA_ON')
    setTitle('')
    setOccurredAtKst('')
    setDescription('')
    setEditingId(null)
  }

  function submit() {
    const body: AdminEventRequest = {
      eventType,
      title: title.trim(),
      occurredAt: kstLocalToUtcIso(occurredAtKst), // KST 현지 시각 → UTC '...Z' (D-08)
      description: description.trim() ? description.trim() : undefined,
    }
    const onSuccess = (text: string) => () => {
      setFeedback({ kind: 'success', text })
      resetForm()
    }
    const onError = () => setFeedback({ kind: 'error', text: MUTATION_FAIL })

    if (editingId !== null) {
      replaceEvent.mutate({ id: editingId, body }, { onSuccess: onSuccess('변경을 저장했어요.'), onError })
    } else {
      createEvent.mutate(body, { onSuccess: onSuccess('이벤트를 등록했어요.'), onError })
    }
  }

  function startEdit(event: GameEventResponse) {
    setEditingId(event.id)
    setEventType(event.eventType)
    setTitle(event.title)
    setOccurredAtKst(utcIsoToKstLocal(event.occurredAt)) // UTC → KST 미리 채우기 (D-08)
    setDescription(event.description ?? '')
    setConfirmingDeleteId(null)
    setFeedback(null)
  }

  function confirmDelete(id: number) {
    deleteEvent.mutate(id, {
      onSuccess: () => {
        setFeedback({ kind: 'success', text: '이벤트를 삭제했어요.' })
        setConfirmingDeleteId(null)
        if (editingId === id) resetForm()
      },
      onError: () => setFeedback({ kind: 'error', text: MUTATION_FAIL }),
    })
  }

  // occurredAt은 UTC ISO '...Z' 문자열이라 사전순 내림차순 정렬이 곧 시간순이다(최신순).
  const events = eventsQuery.data
    ? [...eventsQuery.data].sort((a, b) => b.occurredAt.localeCompare(a.occurredAt))
    : []

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-xl">게임 이벤트</CardTitle>
      </CardHeader>
      <CardContent className="space-y-6">
        {/* 인라인 생성/수정 폼(D-07). 입력란은 세로로 쌓고, 라벨↔입력 sm/8px, 입력란 사이 md/16px. */}
        <form
          className="space-y-4"
          onSubmit={(event) => {
            event.preventDefault()
            if (isSubmitting) return
            submit()
          }}
        >
          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="event-type">
              이벤트 유형
            </label>
            <Select value={eventType} onValueChange={(value) => setEventType(value as EventType)}>
              <SelectTrigger id="event-type" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {EVENT_TYPE_ORDER.map((type) => (
                  <SelectItem key={type} value={type}>
                    {EVENT_TYPE_LABELS[type]}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="event-title">
              제목
            </label>
            <Input
              id="event-title"
              value={title}
              onChange={(event) => setTitle(event.target.value)}
              required
            />
          </div>

          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="event-occurred-at">
              발생 시각 (KST)
            </label>
            <Input
              id="event-occurred-at"
              type="datetime-local"
              value={occurredAtKst}
              onChange={(event) => setOccurredAtKst(event.target.value)}
              required
            />
          </div>

          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="event-description">
              설명 (선택)
            </label>
            <Textarea
              id="event-description"
              value={description}
              onChange={(event) => setDescription(event.target.value)}
            />
          </div>

          <div className="flex items-center gap-2">
            <Button type="submit" disabled={isSubmitting || title.trim() === '' || occurredAtKst === ''}>
              {isEditing
                ? isSubmitting
                  ? '저장 중…'
                  : '변경 저장'
                : isSubmitting
                  ? '등록 중…'
                  : '이벤트 등록'}
            </Button>
            {isEditing && (
              <Button type="button" variant="outline" onClick={resetForm} disabled={isSubmitting}>
                취소
              </Button>
            )}
          </div>
        </form>

        {feedback && (
          <p className={feedback.kind === 'error' ? 'text-destructive text-base' : 'text-base'}>
            {feedback.text}
          </p>
        )}

        {/* 이벤트 목록: occurred_at 내림차순. 로딩/빈 상태/오류는 AsyncBoundary가 맡는다(D-10). */}
        <AsyncBoundary
          status={eventsQuery.status}
          isEmpty={events.length === 0}
          onRetry={() => eventsQuery.refetch()}
          emptyHeading="등록된 이벤트가 없어요"
          emptyBody="위 폼에서 첫 게임 이벤트를 등록하면 목록에 표시됩니다."
          errorMessage={CONNECTION_ERROR}
        >
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>유형</TableHead>
                <TableHead>제목</TableHead>
                <TableHead>발생 시각</TableHead>
                <TableHead className="text-right">관리</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {events.map((event) => (
                <TableRow key={event.id}>
                  <TableCell className="font-semibold">{EVENT_TYPE_LABELS[event.eventType]}</TableCell>
                  <TableCell className="whitespace-normal">{event.title}</TableCell>
                  <TableCell className="tabular-nums">{formatKst(event.occurredAt)}</TableCell>
                  <TableCell className="text-right">
                    {confirmingDeleteId === event.id ? (
                      // 인라인 2단계 삭제 확인(D-09). 행의 버튼 자리를 그대로 대신한다.
                      <div className="flex flex-wrap items-center justify-end gap-2">
                        <span className="text-muted-foreground text-sm">
                          이 이벤트를 삭제할까요? 되돌릴 수 없습니다.
                        </span>
                        <Button
                          size="sm"
                          variant="destructive"
                          onClick={() => confirmDelete(event.id)}
                          disabled={deleteEvent.isPending}
                        >
                          삭제
                        </Button>
                        <Button
                          size="sm"
                          variant="outline"
                          onClick={() => setConfirmingDeleteId(null)}
                          disabled={deleteEvent.isPending}
                        >
                          취소
                        </Button>
                      </div>
                    ) : (
                      <div className="flex items-center justify-end gap-2">
                        <Button size="sm" variant="outline" onClick={() => startEdit(event)}>
                          수정
                        </Button>
                        <Button
                          size="sm"
                          variant="destructive"
                          onClick={() => {
                            setConfirmingDeleteId(event.id)
                            setFeedback(null)
                          }}
                        >
                          삭제
                        </Button>
                      </div>
                    )}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </AsyncBoundary>
      </CardContent>
    </Card>
  )
}
