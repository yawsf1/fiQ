import { useQuery } from '@tanstack/react-query'
import { LifeBuoy, Trash2, Users } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams } from 'react-router'
import { z } from 'zod'
import { Medina, NEIGHBOURHOOD } from '@/design/Medina'
import {
  Badge,
  Button,
  ButtonLink,
  Card,
  Confirm,
  DemoTag,
  Dialog,
  EmptyState,
  Field,
  FormError,
  Loaded,
  PageHead,
  Panel,
  Segmented,
  Textarea,
} from '@/design/ui'
import { useAct } from '@/lib/act'
import { api, get, type IndicatorResult, type Submitted } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { limit, text, useApiForm } from '@/lib/forms'
import { useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'
import { Ask } from './Ask'
import { RISKY, Sources, Verdict } from './Verdict'
import { WarnOthers } from './WarnOthers'

export function ResultPage() {
  const { id = '' } = useParams()
  const { t } = useTranslation()
  useTitle(t('result.title'))
  const q = useQuery({
    queryKey: ['submission', id],
    queryFn: ({ signal }) => get<Submitted>(`/api/v1/submissions/${id}`, signal),
    refetchInterval: (s) => (s.state.data && ['RECEIVED', 'ANALYZING'].includes(s.state.data.status) ? 900 : false),
  })
  return (
    <>
      <Loaded query={q}>
        {(s) =>
          s.status === 'COMPLETED' ? (
            <Done s={s} />
          ) : s.status === 'NEEDS_INPUT' ? (
            <Transcript s={s} />
          ) : s.status === 'FAILED' ? (
            <Failed />
          ) : (
            <Working kind={s.kind} />
          )
        }
      </Loaded>
    </>
  )
}

function Working({ kind }: { kind: string }) {
  const { t } = useTranslation()
  return (
    <Card className="grid items-center gap-8 sm:grid-cols-[16rem_1fr]">
      <Medina size={6} buildings={NEIGHBOURHOOD} waves={[{ x: 2, y: 2, reach: 1.6 }]} title="" className="w-full animate-pulse" />
      <div role="status">
        <h1>{t('result.working')}</h1>
        <p className="mt-2 text-ink-2">{t(kind === 'IMAGE' ? 'result.workingImage' : 'result.workingDetail')}</p>
      </div>
    </Card>
  )
}
function Failed() {
  const { t } = useTranslation()
  return (
    <EmptyState
      as="h1"
      mood="calm"
      title={t('error.internal')}
      action={
        <ButtonLink variant="primary" to="/check">
          {t('result.another')}
        </ButtonLink>
      }
    >
      {t('result.failed')}
    </EmptyState>
  )
}

/** Shown when OCR or speech recognition could not read enough: the person types what they see or heard. */
function Transcript({ s }: { s: Submitted }) {
  const { t } = useTranslation()
  const act = useAct((content: string) => api('POST', `/api/v1/submissions/${s.id}/transcript`, { body: { content } }), {
    refresh: [['submission', s.id], ['submissions']],
  })
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({ content: text('TextRequest', 'content') }),
    defaults: { content: s.content ?? '' },
    submit: (v) => act.mutateAsync(v.content),
  })
  const { errors } = form.formState
  return (
    <form onSubmit={onSubmit} noValidate className="space-y-5 rounded-lg border border-line bg-surface p-5 sm:p-6">
      <PageHead title={t(s.kind === 'VOICE' ? 'transcript.voice' : 'transcript.image')}>{t('transcript.detail')}</PageHead>
      <Field
        label={t('transcript.label')}
        error={errors.content}
        count={{ value: form.watch('content').length, max: limit('TextRequest', 'content') }}
      >
        {(a) => <Textarea {...a} {...form.register('content')} autoFocus className="min-h-40" />}
      </Field>
      <FormError message={errors.root?.message} />
      <Button type="submit" variant="primary" size="lg" loading={pending}>
        {t('check.submit')}
      </Button>
    </form>
  )
}

function Done({ s }: { s: Submitted }) {
  const { t } = useTranslation()
  const f = useFormat()
  const navigate = useNavigate()
  const a = s.analysis
  const risky = RISKY.includes(a.risk)
  const remove = useAct(() => api('DELETE', `/api/v1/submissions/${s.id}`), {
    done: 'result.deleted',
    refresh: [['submissions']],
    onSuccess: () => navigate('/history', { replace: true }),
  })
  return (
    <>
      <h1 className="sr-only">{t('result.title')}</h1>
      <div className="mb-4 flex flex-wrap items-center gap-x-3 gap-y-1 text-[0.9rem] text-ink-2">
        <span>
          {t(`kind.${s.kind}`)} · {f.ago(s.createdAt)}
        </span>
        {s.duplicate && <Badge>{t('history.duplicate')}</Badge>}
        {s.demo && <DemoTag />}
      </div>
      <Verdict analysis={a} />
      {risky && (
        <div className="mt-5 actions">
          <ButtonLink variant="primary" size="lg" to={`/first-aid?from=${s.id}`}>
            <LifeBuoy className="size-5" /> {t('result.aid')}
          </ButtonLink>
          <WarnOthers analysis={a} />
          <ShareWithFamily id={s.id} />
        </div>
      )}
      {a.campaign && (
        <Link
          to={`/radar/${a.campaign.id}`}
          className="mt-5 flex flex-wrap items-center justify-between gap-4 rounded-lg bg-band px-5 py-4 text-on-band"
        >
          <span>
            <span className="block text-[0.94rem]">
              {t(
                a.campaign.otherWords
                  ? 'result.campaignOtherWords'
                  : a.campaignVerified
                    ? 'result.campaignVerified'
                    : 'result.campaignCandidate',
              )}
            </span>
            <bdi className="font-display text-[1.15rem] font-semibold">{a.campaign.name}</bdi>
          </span>
          <span className="link">{t('result.seeCampaign', { n: f.number(a.campaign.reports) })}</span>
        </Link>
      )}
      <div className="mt-5">
        <Ask analysis={a} submissionId={s.id} />
      </div>
      {a.indicators.length > 0 && (
        <Panel title={t('result.indicators')} detail={t('result.indicatorsHelp')} flush className="mt-5">
          <ul className="divide-y divide-line">
            {a.indicators.map((i) => (
              <Indicator key={i.display} i={i} />
            ))}
          </ul>
        </Panel>
      )}
      <Panel title={t('result.content')} className="mt-5">
        <blockquote dir="auto" tabIndex={0} className="max-h-64 overflow-y-auto whitespace-pre-wrap [overflow-wrap:anywhere]">
          {s.content}
        </blockquote>
        <div className="mt-4 border-t border-line pt-2">
          <Sources analysis={a} />
        </div>
      </Panel>
      <div className="mt-5 actions">
        <ButtonLink to="/check">{t('result.another')}</ButtonLink>
        <Confirm
          title={t('result.deleteTitle')}
          action={t('common.delete')}
          onConfirm={() => remove.mutateAsync()}
          trigger={(open) => (
            <Button variant="quiet" onClick={open}>
              <Trash2 className="size-4" /> {t('common.delete')}
            </Button>
          )}
        >
          {t('result.deleteDetail')}
        </Confirm>
      </div>
    </>
  )
}

type Stance = 'CONFIRM' | 'DISPUTE'
export function Indicator({ i }: { i: Omit<IndicatorResult, 'status'> & { status: string } }) {
  const { t } = useTranslation()
  const [disputing, setDisputing] = useState(false)
  const [mine, setMine] = useState<Stance>()
  const stance = useAct((v: { stance: Stance; reason?: string }) => api('POST', `/api/v1/indicators/${i.id}/stance`, { body: v }), {
    done: 'indicator.thanks',
    onSuccess: (_, v) => {
      setMine(v.stance)
      setDisputing(false)
    },
  })
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({ reason: text('StanceRequest', 'reason') }),
    defaults: { reason: '' },
    submit: (v) => stance.mutateAsync({ stance: 'DISPUTE', reason: v.reason }),
  })
  return (
    <li className="flex flex-wrap items-center gap-x-4 gap-y-2 px-5 py-3">
      <span className="min-w-0 flex-1 basis-56">
        <span className="ltr-data block font-semibold [overflow-wrap:anywhere] rtl:text-end">{i.display}</span>
        <span className="text-[0.9rem] text-ink-2">
          {i.reports > 0 ? t('indicator.known', { count: i.independentReporters }) : t('indicator.new')}
        </span>
      </span>
      {i.status === 'CLEARED' && <Badge tone="safe">{t('indicator.CLEARED')}</Badge>}
      {i.status === 'CONFIRMED' && <Badge tone="danger">{t('indicator.CONFIRMED')}</Badge>}
      {i.id && i.reports > 0 && (
        <span className="flex gap-1">
          <Button
            size="sm"
            variant={mine === 'CONFIRM' ? 'secondary' : 'quiet'}
            aria-pressed={mine === 'CONFIRM'}
            loading={stance.isPending && !disputing}
            onClick={() => stance.mutate({ stance: 'CONFIRM' })}
          >
            {t('indicator.confirm')}
          </Button>
          <Button
            size="sm"
            variant={mine === 'DISPUTE' ? 'secondary' : 'quiet'}
            aria-pressed={mine === 'DISPUTE'}
            onClick={() => setDisputing(true)}
          >
            {t('indicator.dispute')}
          </Button>
        </span>
      )}
      <Dialog open={disputing} onClose={() => setDisputing(false)} title={t('indicator.disputeTitle')}>
        <form onSubmit={onSubmit} noValidate className="space-y-5">
          <p className="text-ink-2">{t('indicator.disputeDetail')}</p>
          <Field
            label={t('indicator.reason')}
            error={form.formState.errors.reason}
            count={{ value: form.watch('reason').length, max: limit('StanceRequest', 'reason') }}
          >
            {(a) => <Textarea {...a} {...form.register('reason')} />}
          </Field>
          <FormError message={form.formState.errors.root?.message} />
          <Button type="submit" variant="primary" loading={pending}>
            {t('indicator.send')}
          </Button>
        </form>
      </Dialog>
    </li>
  )
}

function ShareWithFamily({ id }: { id: string }) {
  const { t } = useTranslation()
  const me = useMe()
  const [open, setOpen] = useState(false)
  const [level, setLevel] = useState<'summary' | 'full'>('summary')
  const share = useAct(() => api('POST', '/api/v1/family/alerts', { body: { submissionId: id, includeMessage: level === 'full' } }), {
    done: 'share.done',
    refresh: [['family']],
    onSuccess: () => setOpen(false),
  })
  if (!me?.account?.familyId) return null
  return (
    <>
      <Button size="lg" onClick={() => setOpen(true)}>
        <Users className="size-5" /> {t('share.open')}
      </Button>
      <Dialog open={open} onClose={() => setOpen(false)} title={t('share.title')}>
        <p className="text-ink-2">{t('share.detail')}</p>
        <div className="my-5">
          <Segmented
            label={t('share.title')}
            value={level}
            onChange={setLevel}
            options={[
              { value: 'summary', label: t('share.summary') },
              { value: 'full', label: t('share.full') },
            ]}
          />
        </div>
        <Card className="bg-sunken p-4 sm:p-4">
          {t(level === 'full' ? 'share.fullPreview' : 'share.summaryPreview', { name: me.user.name })}
        </Card>
        <Button variant="primary" className="mt-6" loading={share.isPending} onClick={() => share.mutate()}>
          {t('share.send')}
        </Button>
      </Dialog>
    </>
  )
}
