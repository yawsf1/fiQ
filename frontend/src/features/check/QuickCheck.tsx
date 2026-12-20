import { useMutation } from '@tanstack/react-query'
import { ArrowRight, ClipboardPaste } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button, ButtonLink, Card, Field, FormError, Note, Textarea } from '@/design/ui'
import { api, ApiError, type Analysis } from '@/lib/api'
import { issue, limit, text } from '@/lib/forms'
import { canPaste, type Shared } from '@/lib/device'
import { useMe } from '@/lib/session'
import { SAMPLES } from './kinds'
import { Ask } from './Ask'
import { RISKY, Verdict } from './Verdict'
import { WarnOthers } from './WarnOthers'

const MAX = limit('TextRequest', 'content')
const rule = text('TextRequest', 'content')

/** The landing page's main button is the product itself: no account, nothing stored. */
export function QuickCheck({ value, onChange, shared }: { value: string; onChange: (v: string) => void; shared?: Shared }) {
  const { t } = useTranslation()
  const me = useMe()
  const [problem, setProblem] = useState<string>()
  const box = useRef<HTMLTextAreaElement>(null)
  const check = useMutation({
    mutationFn: (content: string) => api<Analysis>('POST', '/api/v1/public/quick-check', { body: { content } }),
    meta: { inline: true },
  })
  const run = (v = value) => {
    const r = rule.safeParse(v)
    setProblem(r.success ? undefined : r.error.issues[0]!.message)
    if (r.success) check.mutate(v)
    else box.current?.focus()
  }
  const edit = (v: string) => {
    onChange(v)
    setProblem(undefined)
    check.reset()
  }
  // Shared from another app: the answer is what the person came for, so nothing is left to press.
  useEffect(() => {
    if (shared?.text) run(shared.text)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [shared])
  const paste = () =>
    navigator.clipboard.readText().then(
      (v) => {
        edit(v)
        run(v)
      },
      () => setProblem(issue('paste.denied')),
    )
  return (
    <Card className="text-start shadow-2" id="check">
      <form
        noValidate
        onSubmit={(e) => {
          e.preventDefault()
          run()
        }}
      >
        <Field
          label={t('quick.label')}
          count={{ value: value.length, max: MAX }}
          error={problem ? { type: 'custom', message: problem } : undefined}
        >
          {(a) => (
            <Textarea
              ref={box}
              {...a}
              value={value}
              maxLength={MAX}
              onChange={(e) => edit(e.target.value)}
              placeholder={t('quick.placeholder')}
              className="min-h-32"
            />
          )}
        </Field>
        {shared?.file && !check.data && <Note className="mt-3">{t('shared.needsAccount')}</Note>}
        {!check.data && (
          <div className="mt-3 flex flex-wrap items-center gap-2 text-[0.9rem]">
            <span className="text-ink-2">{t('quick.try')}</span>
            {SAMPLES.map((s) => (
              <button
                key={s.id}
                type="button"
                className="min-h-9 rounded-md bg-accent-soft px-3 font-medium transition-colors hover:bg-saffron hover:text-on-saffron"
                onClick={() => {
                  edit(s.text)
                  run(s.text)
                }}
              >
                {t(`sample.${s.id}`)}
              </button>
            ))}
          </div>
        )}
        {check.error && (
          <div className="mt-4">
            <FormError
              message={check.error instanceof ApiError ? issue(check.error.messageKey, check.error.params) : issue('error.internal')}
            />
          </div>
        )}
        {!check.data && (
          <div className="mt-5 actions">
            <Button type="submit" variant="primary" size="lg" loading={check.isPending} className="flex-1 basis-48">
              {t('quick.submit')}
            </Button>
            {canPaste() && !value && (
              <Button size="lg" onClick={() => void paste()} className="flex-1 basis-48">
                <ClipboardPaste className="size-5" /> {t('paste.open')}
              </Button>
            )}
          </div>
        )}
      </form>
      {check.data && (
        <div className="mt-5">
          <Verdict analysis={check.data} compact />
          <div className="mt-6 actions">
            <ButtonLink variant="primary" to={me ? '/check' : '/register'}>
              {me ? t('quick.full') : t('quick.join')}
              <ArrowRight className="size-4 rtl:-scale-x-100" />
            </ButtonLink>
            {RISKY.includes(check.data.risk) && <WarnOthers analysis={check.data} size="md" />}
            <Button onClick={() => edit('')}>{t('quick.again')}</Button>
          </div>
          <div className="mt-6">
            <Ask analysis={check.data} content={value} bare />
          </div>
        </div>
      )}
      <p className="mt-4 text-[0.86rem] text-ink-2">{t('quick.privacy')}</p>
    </Card>
  )
}
