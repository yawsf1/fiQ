import { useQuery } from '@tanstack/react-query'
import { Download, Plus, X } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate, useParams } from 'react-router'
import { z } from 'zod'
import { DateTimeField } from '@/design/DateTime'
import {
  Badge,
  Button,
  Card,
  Checkbox,
  Confirm,
  Dialog,
  Field,
  FormError,
  Input,
  Loaded,
  Meter,
  Panel,
  Select,
  TextLink,
  Textarea,
} from '@/design/ui'
import { useAct } from '@/lib/act'
import { api, get, type Incident } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { issue, limit, text, useApiForm } from '@/lib/forms'
import { useTitle } from '@/lib/title'

export function IncidentPage() {
  const { id } = useParams()
  const { t, i18n } = useTranslation()
  const q = useQuery({
    queryKey: ['incident', id, i18n.language],
    queryFn: ({ signal }) => get<Incident>(`/api/v1/incidents/${id}`, signal),
  })
  useTitle(q.data && t(`scenario.${q.data.scenario}`))
  return (
    <>
      <TextLink to="/first-aid">{t('nav.aid')}</TextLink>
      <Loaded query={q}>{(i) => <View i={i} />}</Loaded>
    </>
  )
}

function View({ i }: { i: Incident }) {
  const { t } = useTranslation()
  const f = useFormat()
  const navigate = useNavigate()
  const [adding, setAdding] = useState(false)
  const url = `/api/v1/incidents/${i.id}`
  const refresh = [['incident', i.id], ['incidents']]
  const step = useAct((v: { code: string; done: boolean }) => api('PUT', `${url}/steps/${v.code}`, { body: { done: v.done } }), { refresh })
  // The tick shows at once on a slow connection, and goes back if saving fails.
  const ticked = (s: { code: string; done: boolean }) => (step.isPending && step.variables.code === s.code ? step.variables.done : s.done)
  const status = useAct((a: 'resolve' | 'reopen') => api('POST', `${url}/${a}`), { refresh })
  const drop = useAct((e: string) => api('DELETE', `${url}/evidence/${e}`), { refresh })
  const remove = useAct(() => api('DELETE', url), { refresh: [['incidents']], onSuccess: () => navigate('/first-aid', { replace: true }) })
  const download = useAct(() => api<string>('GET', `${url}/summary`, { text: true }), {
    onSuccess: (html) => {
      const a = document.createElement('a')
      a.href = URL.createObjectURL(new Blob([html], { type: 'text/html' }))
      a.download = `fiq-${i.createdAt.slice(0, 10)}.html`
      a.click()
      setTimeout(() => URL.revokeObjectURL(a.href), 1000)
    },
  })
  const done = i.steps.filter((s) => s.done).length
  const closed = i.status === 'RESOLVED'
  return (
    <>
      <header className="mt-3 flex flex-wrap items-center justify-between gap-4">
        <h1 tabIndex={-1}>{t(`scenario.${i.scenario}`)}</h1>
        {closed && <Badge tone="safe">{t('incident.RESOLVED')}</Badge>}
      </header>
      <p className="mb-2 mt-3 text-ink-2" role="status">
        {t('aid.progress', { done, total: i.steps.length })}
      </p>
      <Meter value={done / i.steps.length} label={t('aid.progress', { done, total: i.steps.length })} tone="safe" />
      <div className="mt-5 grid items-start gap-5 xl:grid-cols-2">
        <ul className="divide-y divide-line rounded-lg border border-line bg-surface">
          {i.steps.map((s) => (
            <li key={s.code} className={`px-5 py-3.5 ${s.urgent && !s.done ? 'bg-danger-soft' : ''}`}>
              <Checkbox checked={ticked(s)} onChange={(v) => step.mutate({ code: s.code, done: v })}>
                <span className={`block font-semibold leading-snug ${s.done ? 'text-ink-2 line-through' : ''}`}>{s.title}</span>
                {!s.done && <span className="mt-0.5 block text-[0.95rem] text-ink-2">{s.detail}</span>}
              </Checkbox>
            </li>
          ))}
        </ul>
        <Details i={i} refresh={refresh} />
        <Panel
          title={t('incident.evidence')}
          flush
          action={
            <Button size="sm" onClick={() => setAdding(true)}>
              <Plus className="size-4" /> {t('incident.addEvidence')}
            </Button>
          }
        >
          {i.evidence.length === 0 ? (
            <p className="p-5 text-ink-2">{t('incident.noEvidence')}</p>
          ) : (
            <ul className="divide-y divide-line">
              {i.evidence.map((e) => (
                <li key={e.id} className="flex items-start gap-4 px-5 py-3">
                  <span className="min-w-0 flex-1">
                    <span className="text-[0.88rem] text-ink-2">
                      {t(`evidence.${e.type}`)}
                      {e.happenedAt && ` · ${f.dateTime(e.happenedAt)}`}
                    </span>
                    <bdi dir="auto" className="block [overflow-wrap:anywhere]">
                      {e.detail}
                    </bdi>
                  </span>
                  <button
                    type="button"
                    aria-label={t('common.remove')}
                    onClick={() => drop.mutate(e.id)}
                    className="grid size-10 place-items-center rounded-sm text-ink-2 hover:bg-muted-soft"
                  >
                    <X className="size-4" />
                  </button>
                </li>
              ))}
            </ul>
          )}
        </Panel>
        <Card className="flex flex-wrap items-center justify-between gap-5">
          <div className="min-w-0 flex-1 basis-60">
            <h2 className="text-[1.02rem]">{t('incident.summary')}</h2>
            <p className="mt-1 text-[0.95rem] text-ink-2">{t('incident.summaryDetail')}</p>
          </div>
          <Button variant="primary" loading={download.isPending} onClick={() => download.mutate()}>
            <Download className="size-5" /> {t('incident.download')}
          </Button>
        </Card>
      </div>
      <div className="mt-5 actions">
        <Button loading={status.isPending} onClick={() => status.mutate(closed ? 'reopen' : 'resolve')}>
          {t(closed ? 'incident.reopen' : 'incident.resolve')}
        </Button>
        <Confirm
          title={t('incident.deleteTitle')}
          action={t('common.delete')}
          onConfirm={() => remove.mutateAsync()}
          trigger={(open) => (
            <Button variant="quiet" onClick={open}>
              {t('common.delete')}
            </Button>
          )}
        >
          {t('incident.deleteDetail')}
        </Confirm>
      </div>
      <EvidenceForm id={i.id} open={adding} onClose={() => setAdding(false)} />
    </>
  )
}

const amountRule = z.string().superRefine((v, c) => {
  if (v && (!/^\d+$/.test(v) || Number(v) > 100_000_000)) c.addIssue({ code: 'custom', message: issue('validation.invalid') })
})
function Details({ i, refresh }: { i: Incident; refresh: string[][] }) {
  const { t } = useTranslation()
  const save = useAct(
    (v: { amount: string; notes: string; occurredAt: string | null }) =>
      api('PUT', `/api/v1/incidents/${i.id}`, {
        body: { amountMad: v.amount ? Number(v.amount) : null, notes: v.notes || null, occurredAt: v.occurredAt },
      }),
    { done: 'common.saved', refresh },
  )
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({ amount: amountRule, notes: text('IncidentUpdate', 'notes'), occurredAt: z.string().nullable() }),
    defaults: { amount: i.amountMad ? String(i.amountMad) : '', notes: i.notes ?? '', occurredAt: i.occurredAt ?? null },
    submit: save.mutateAsync,
  })
  const { errors } = form.formState
  return (
    <Panel title={t('incident.details')}>
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <div className="grid gap-5 sm:grid-cols-2">
          <Field label={t('incident.when')} error={errors.occurredAt}>
            {({ id }) => <DateTimeField id={id} value={form.watch('occurredAt')} onChange={(v) => form.setValue('occurredAt', v)} />}
          </Field>
          <Field label={t('incident.amount')} error={errors.amount}>
            {(a) => <Input {...a} {...form.register('amount')} inputMode="numeric" dir="ltr" className="rtl:text-end" />}
          </Field>
        </div>
        <Field
          label={t('incident.notes')}
          error={errors.notes}
          hint={t('incident.notesHint')}
          count={{ value: form.watch('notes').length, max: limit('IncidentUpdate', 'notes') }}
        >
          {(a) => <Textarea {...a} {...form.register('notes')} />}
        </Field>
        <FormError message={errors.root?.message} />
        <Button type="submit" loading={pending}>
          {t('common.save')}
        </Button>
      </form>
    </Panel>
  )
}
const TYPES = ['TRANSACTION', 'MESSAGE', 'PHONE', 'LINK', 'ACCOUNT', 'SCREENSHOT', 'OTHER'] as const
function EvidenceForm({ id, open, onClose }: { id: string; open: boolean; onClose: () => void }) {
  const { t } = useTranslation()
  const add = useAct((v: object) => api('POST', `/api/v1/incidents/${id}/evidence`, { body: v }), {
    refresh: [['incident', id]],
    onSuccess: () => {
      form.reset()
      onClose()
    },
  })
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({ type: z.enum(TYPES), detail: text('EvidenceRequest', 'detail'), happenedAt: z.string().nullable() }),
    defaults: { type: 'TRANSACTION', detail: '', happenedAt: null },
    submit: add.mutateAsync,
  })
  const { errors } = form.formState
  const type = form.watch('type')
  return (
    <Dialog open={open} onClose={onClose} title={t('incident.addEvidence')}>
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <Field label={t('incident.type')}>
          {({ id: i }) => (
            <Select
              id={i}
              value={type}
              onChange={(v) => form.setValue('type', v)}
              options={TYPES.map((x) => ({ value: x, label: t(`evidence.${x}`) }))}
            />
          )}
        </Field>
        <Field
          label={t('incident.detail')}
          hint={t(`evidence.${type}.hint`)}
          error={errors.detail}
          count={{ value: form.watch('detail').length, max: limit('EvidenceRequest', 'detail') }}
        >
          {(a) => <Textarea {...a} {...form.register('detail')} />}
        </Field>
        <Field label={t('incident.happened')} error={errors.happenedAt}>
          {({ id: i }) => <DateTimeField id={i} value={form.watch('happenedAt')} onChange={(v) => form.setValue('happenedAt', v)} />}
        </Field>
        <FormError message={errors.root?.message} />
        <Button type="submit" variant="primary" loading={pending}>
          {t('incident.add')}
        </Button>
      </form>
    </Dialog>
  )
}
