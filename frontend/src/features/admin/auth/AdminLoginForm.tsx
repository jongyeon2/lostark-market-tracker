import { useState } from 'react'

import logo from '@/assets/logo.webp'
import { Button } from '@/components/ui/button'

import { Field, FIELD } from '../Field'
import { useAdminAuth } from './AdminAuthContext'

/*
  관리자 로그인. 로그인하기 전에는 이 화면만 만들어진다. 비밀번호는 이 컴포넌트의 상태에만 있고 화면에 글자로 보이거나
  로그에 남지 않는다.
*/
export function AdminLoginForm() {
  const { notice, login } = useAdminAuth()
  const [secret, setSecret] = useState('')
  const [submitting, setSubmitting] = useState(false)

  return (
    <div className="bg-background flex min-h-screen items-center justify-center px-5 py-12">
      <form
        className="w-full max-w-sm space-y-5 rounded-2xl border p-6"
        onSubmit={(event) => {
          event.preventDefault()
          if (submitting) return
          setSubmitting(true)
          void login(secret).finally(() => setSubmitting(false))
        }}
      >
        <h1 className="flex items-center gap-3">
          <img src={logo} alt="Loaket" width={480} height={120} className="h-10 w-auto" />
          <span className="bg-muted rounded-lg px-2.5 py-1 text-sm font-semibold">관리자</span>
        </h1>
        <Field label="비밀번호">
          <input
            type="password"
            autoComplete="current-password"
            className={FIELD}
            value={secret}
            onChange={(event) => setSecret(event.target.value)}
            disabled={submitting}
          />
        </Field>
        {notice !== null && (
          <p role="alert" className="text-destructive text-sm">
            {notice}
          </p>
        )}
        <Button
          type="submit"
          className="h-11 w-full rounded-xl text-base"
          disabled={submitting || secret.length === 0}
        >
          {submitting ? '확인 중…' : '로그인'}
        </Button>
      </form>
    </div>
  )
}
