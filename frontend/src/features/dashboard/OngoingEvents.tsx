import { useState } from 'react'

import { koreanDate } from '@/lib/dateText'
import { useNews } from '@/lib/queries'

const COLLAPSED_EVENTS = 3

/** 게임에서 진행 중인 이벤트. 끝난 것은 서버가 걸러서 보낸다. 없거나 불러오지 못하면 구역을 그리지 않는다. */
export function OngoingEvents() {
  const [expanded, setExpanded] = useState(false)
  const events = useNews().data?.events ?? []
  if (events.length === 0) return null

  return (
    <section>
      <div className="mb-4 flex items-center justify-between">
        <h2 className="text-lg font-bold md:text-xl">진행 중인 이벤트</h2>
        {events.length > COLLAPSED_EVENTS && (
          <button
            type="button"
            aria-expanded={expanded}
            onClick={() => setExpanded((prev) => !prev)}
            className="hover:text-primary focus-visible:ring-ring rounded text-sm font-medium transition-colors focus-visible:ring-2 focus-visible:outline-none"
          >
            {expanded ? '접기' : `${events.length}개 모두 보기`}
          </button>
        )}
      </div>
      <ul className="grid gap-4 md:grid-cols-3">
        {(expanded ? events : events.slice(0, COLLAPSED_EVENTS)).map((event) => (
          <li key={event.link}>
            <a
              href={event.link}
              target="_blank"
              rel="noopener noreferrer"
              className="bg-card hover:border-primary focus-visible:ring-ring flex h-full items-center gap-4 rounded-2xl border p-3 transition-colors focus-visible:ring-2 focus-visible:outline-none md:max-lg:flex-col md:max-lg:items-start"
            >
              {event.thumbnail && (
                // 바로 옆에 제목이 있으므로 화면 낭독기가 두 번 읽지 않도록 alt를 비운다.
                <img
                  src={event.thumbnail}
                  alt=""
                  loading="lazy"
                  className="bg-muted aspect-video w-32 shrink-0 rounded-xl object-cover md:max-lg:w-full lg:w-36"
                />
              )}
              <div className="min-w-0">
                <p className="line-clamp-2 text-sm font-semibold break-keep">{event.title}</p>
                <p className="text-muted-foreground mt-0.5 text-sm">{koreanDate(event.endDate)}까지</p>
              </div>
            </a>
          </li>
        ))}
      </ul>
    </section>
  )
}
