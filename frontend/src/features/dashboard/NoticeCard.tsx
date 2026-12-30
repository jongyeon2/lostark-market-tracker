import { useState, type ReactNode } from 'react'

import { AsyncBoundary } from '@/components/state/AsyncBoundary'
import { Button } from '@/components/ui/button'
import { koreanDate, shortDate } from '@/lib/dateText'
import { useCoupons, useNews } from '@/lib/queries'
import type { Coupon, NewsNotice } from '@/lib/schemas'
import { cn } from '@/lib/utils'

// 옆 시세 표와 높이가 비슷해지는 개수.
const MAX_NOTICES = 4

/*
  로스트아크 공지와 쿠폰. 둘은 따로 불러오므로 한쪽이 실패해도 다른 쪽은 보인다.
  공지는 우리 서버의 /api/news에서 받고, 누르면 공식 홈페이지가 새 탭으로 열린다.
*/
export function NoticeCard() {
  const [tab, setTab] = useState<'notice' | 'coupon'>('notice')
  const news = useNews()
  const coupons = useCoupons()
  const notices = news.data?.notices.slice(0, MAX_NOTICES) ?? []
  const couponCount = coupons.data?.length ?? 0

  return (
    <section className="bg-card rounded-2xl border p-4" aria-label="공지와 쿠폰">
      <div className="mb-2 flex gap-1">
        <TabButton active={tab === 'notice'} onClick={() => setTab('notice')}>공지</TabButton>
        <TabButton active={tab === 'coupon'} onClick={() => setTab('coupon')}>
          쿠폰{couponCount > 0 && ` ${couponCount}`}
        </TabButton>
      </div>
      {tab === 'notice' ? (
        <AsyncBoundary status={news.status} onRetry={() => news.refetch()} errorMessage="공지를 불러오지 못했어요.">
          {notices.length === 0 ? <EmptyLine>새 공지가 없어요.</EmptyLine> : (
            <ul>
              {notices.map((notice) => (
                <li key={notice.link}>
                  <NoticeLink
                    notice={notice}
                    className="hover:bg-muted flex items-baseline gap-3 rounded-lg px-2 py-2.5 text-sm"
                  >
                    <span className="text-muted-foreground shrink-0 tabular-nums">{shortDate(notice.date)}</span>
                    <span className="truncate">{notice.title}</span>
                  </NoticeLink>
                </li>
              ))}
            </ul>
          )}
        </AsyncBoundary>
      ) : (
        <AsyncBoundary status={coupons.status} onRetry={() => coupons.refetch()} errorMessage="쿠폰을 불러오지 못했어요.">
          {couponCount === 0 ? <EmptyLine>지금 쓸 수 있는 쿠폰이 없어요.</EmptyLine> : (
            <ul>
              {coupons.data?.map((coupon) => (
                <li key={coupon.id} className="flex items-center gap-3 px-2 py-2">
                  <CouponText coupon={coupon} />
                  <CopyButton code={coupon.code} />
                </li>
              ))}
            </ul>
          )}
        </AsyncBoundary>
      )}
    </section>
  )
}

/** 휴대폰용: 자리가 좁아 가장 새 공지 한 줄과 쿠폰만 보여 준다. 불러오지 못하면 아무것도 그리지 않는다. */
export function NoticeStrip() {
  const notice = useNews().data?.notices[0]
  const coupons = useCoupons().data ?? []
  return (
    <div className="space-y-2 empty:hidden">
      {notice && (
        <NoticeLink notice={notice} className="bg-selected flex items-center gap-3 rounded-2xl px-4 py-3.5 text-sm">
          <span className="text-primary shrink-0 font-bold">공지</span>
          <span className="truncate">{notice.title}</span>
        </NoticeLink>
      )}
      {coupons.map((coupon) => (
        <div key={coupon.id} className="bg-selected flex items-center gap-3 rounded-2xl py-2 pr-2 pl-4 text-sm">
          <span className="text-primary shrink-0 font-bold">쿠폰</span>
          <CouponText coupon={coupon} />
          <CopyButton code={coupon.code} />
        </div>
      ))}
    </div>
  )
}

function TabButton({ active, onClick, children }: { active: boolean; onClick: () => void; children: ReactNode }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        'focus-visible:ring-ring h-10 rounded-full px-4 text-sm font-semibold transition-colors focus-visible:ring-2 focus-visible:outline-none',
        active ? 'bg-selected text-primary' : 'text-muted-foreground hover:text-foreground',
      )}
    >
      {children}
    </button>
  )
}

function NoticeLink({ notice, className, children }: { notice: NewsNotice; className: string; children: ReactNode }) {
  return (
    <a
      href={notice.link}
      target="_blank"
      rel="noopener noreferrer"
      className={cn('focus-visible:ring-ring focus-visible:ring-2 focus-visible:outline-none', className)}
    >
      {children}
    </a>
  )
}

function CouponText({ coupon }: { coupon: Coupon }) {
  return (
    <div className="min-w-0 flex-1">
      <p className="truncate font-semibold">{coupon.code}</p>
      <p className="text-muted-foreground text-xs">{couponPeriod(coupon)}</p>
    </div>
  )
}

/** 아직 시작하지 않은 쿠폰도 목록에 오므로 시작일을 함께 적는다. 예전에 등록한 쿠폰은 시작일이 없다. */
function couponPeriod(coupon: Coupon): string {
  const until = koreanDate(coupon.expiresAt)
  return coupon.startsAt ? `${koreanDate(coupon.startsAt)} ~ ${until}` : `${until}까지`
}

function CopyButton({ code }: { code: string }) {
  const [copied, setCopied] = useState(false)

  async function copy() {
    try {
      await navigator.clipboard.writeText(code)
      setCopied(true)
      setTimeout(() => setCopied(false), 2000)
    } catch {
      // 브라우저가 복사를 막은 경우다. 코드가 화면에 보이므로 직접 옮겨 적을 수 있다.
    }
  }

  return (
    <Button size="sm" variant="outline" onClick={copy}>
      {copied ? '복사됨' : '복사'}
    </Button>
  )
}

function EmptyLine({ children }: { children: ReactNode }) {
  return <p className="text-muted-foreground px-2 py-6 text-sm">{children}</p>
}
