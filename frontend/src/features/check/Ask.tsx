import { useMutation } from '@tanstack/react-query'
import { LifeBuoy, MessageCircleQuestion } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { z } from 'zod'
import { cx } from '@/design/cx'
import { Button, ButtonLink, Field, FormError, Input } from '@/design/ui'
import { api, type Analysis, type QuestionAnswer } from '@/lib/api'
import { limit, text, useApiForm } from '@/lib/forms'
import { RISKY, useScamName } from './Verdict'

const MAX = limit('QuestionRequest', 'question')

/** Questions worth offering for this message: what it asks for decides what may already have happened. */
function suggestions(a: Analysis) {
  if (!RISKY.includes(a.risk)) return ['HOW_TO_CHECK', 'KNOWS_ME', 'SHOULD_I_ANSWER']
  const done = a.actions.includes('NEVER_SHARE_CODE')
    ? 'GAVE_CODE'
    : a.actions.includes('DO_NOT_OPEN_LINK')
      ? 'OPENED_LINK'
      : a.actions.includes('DO_NOT_PAY')
        ? 'PAID'
        : 'REPLIED'
  return [done, 'KNOWS_ME', 'ARE_YOU_SURE', 'TELL_FAMILY']
}

/**
 * The doubts that come after a result, "but he knows my name". fiQ answers the common ones itself, in checked words; only an
 * unusual question goes to an AI model, and the answer says so. Nothing asked here is stored.
 */
export function Ask({
  analysis,
  submissionId,
  content,
  bare,
}: {
  analysis: Analysis
  submissionId?: string
  content?: string
  bare?: boolean
}) {
  const { t } = useTranslation()
  const [asked, setAsked] = useState<{ question: string; answer: QuestionAnswer }[]>([])
  const ask = useMutation({
    mutationFn: (question: string) =>
      submissionId
        ? api<QuestionAnswer>('POST', `/api/v1/submissions/${submissionId}/questions`, { body: { question } })
        : api<QuestionAnswer>('POST', '/api/v1/public/questions', { body: { content, question } }),
    meta: { inline: true },
    onSuccess: (answer, question) => setAsked((all) => [...all.filter((x) => x.question !== question), { question, answer }]),
  })
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({ question: text('QuestionRequest', 'question') }),
    defaults: { question: '' },
    submit: async (v) => {
      await ask.mutateAsync(v.question.trim())
      form.reset()
    },
  })
  const { errors } = form.formState
  const typed = form.watch('question').length
  const left = suggestions(analysis).filter((topic) => !asked.some((x) => x.question === t(`ask.q.${topic}`)))
  return (
    <section className={cx(bare ? 'border-t border-line pt-5' : 'rounded-lg border border-line bg-surface p-5')}>
      <h2 className="flex items-center gap-2 text-[1.02rem]">
        <MessageCircleQuestion className="size-5 shrink-0 text-accent" aria-hidden /> {t('ask.title')}
      </h2>
      <div aria-live="polite">
        {asked.map((x) => (
          <Answer key={x.question} question={x.question} answer={x.answer} analysis={analysis} submissionId={submissionId} />
        ))}
      </div>
      {left.length > 0 && (
        <div className="mt-4 flex flex-wrap gap-2 text-[0.92rem]">
          {left.map((topic) => (
            <button
              key={topic}
              type="button"
              disabled={pending || ask.isPending}
              className="min-h-10 rounded-md bg-accent-soft px-3 py-1.5 text-start font-medium transition-colors hover:bg-saffron hover:text-on-saffron disabled:opacity-60"
              onClick={() => {
                form.clearErrors()
                ask.mutate(t(`ask.q.${topic}`), { onError: () => form.setError('root', { message: 'error.internal' }) })
              }}
            >
              {t(`ask.q.${topic}`)}
            </button>
          ))}
        </div>
      )}
      <form onSubmit={onSubmit} noValidate className="mt-4">
        <Field
          label={t('ask.label')}
          hint={t('ask.hint')}
          error={errors.question}
          count={typed > MAX - 60 ? { value: typed, max: MAX } : undefined}
        >
          {(a) => (
            <div className="flex flex-wrap gap-2">
              <Input
                {...a}
                {...form.register('question')}
                dir="auto"
                autoComplete="off"
                maxLength={MAX}
                placeholder={t('ask.placeholder')}
                className="min-w-0 flex-1 basis-56"
              />
              <Button type="submit" loading={pending || ask.isPending} className="max-sm:flex-1">
                {t('ask.submit')}
              </Button>
            </div>
          )}
        </Field>
        <div className="mt-3 empty:hidden">
          <FormError message={errors.root?.message} />
        </div>
      </form>
    </section>
  )
}

function Answer({
  question,
  answer,
  analysis,
  submissionId,
}: {
  question: string
  answer: QuestionAnswer
  analysis: Analysis
  submissionId?: string
}) {
  const { t, i18n } = useTranslation()
  const name = useScamName()(analysis)
  const risky = RISKY.includes(analysis.risk)
  // A few answers differ when fiQ found nothing alarming: it must not speak of a scam it did not see.
  const calm = `answer.${answer.topic}.calm`
  const said = answer.text ?? t(!risky && i18n.exists(calm) ? (calm as string) : `answer.${answer.topic}`)
  return (
    <div className="rise mt-4 border-s-4 border-accent ps-4">
      <p className="font-semibold [overflow-wrap:anywhere]" dir="auto">
        {question}
      </p>
      {answer.topic === 'WHAT_THEY_WANT' && risky && name && <p className="mt-1">{t('ask.looksLike', { what: name })}</p>}
      <p className="mt-1" dir="auto">
        {said}
      </p>
      {answer.topic === 'WHAT_NOW' && (
        <ul className="mt-1 list-disc ps-5">
          {analysis.actions.map((code) => (
            <li key={code}>{t(`action.${code}.title`)}</li>
          ))}
        </ul>
      )}
      {answer.scenario && (
        <ButtonLink
          variant="primary"
          size="sm"
          className="mt-3"
          to={`/first-aid/${answer.scenario}${submissionId ? `?from=${submissionId}` : ''}`}
        >
          <LifeBuoy className="size-4" aria-hidden /> {t('ask.aid')}
        </ButtonLink>
      )}
      {answer.topic === 'AI' && <p className="mt-2 text-[0.86rem] text-ink-2">{t('ask.byAi')}</p>}
    </div>
  )
}
