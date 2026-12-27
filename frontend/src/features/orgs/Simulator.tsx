import { useMutation } from '@tanstack/react-query'
import { ArrowRight, CircleCheck, Hand, TriangleAlert } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { z } from 'zod'
import { cx } from '@/design/cx'
import { Button, Code, Dialog, Field, FormError, Input, Note, PageHead } from '@/design/ui'
import { api, type NewKey, type Org, type Transfer } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { issue, text, useApiForm } from '@/lib/forms'
import { useTitle } from '@/lib/title'
import { WithOrg } from './OrgPages'

/** Non-existent accounts under a bank code nobody uses (999). */
const ACCOUNTS = [
  { id: 'clean', rib: '999780000000000000009902' },
  { id: 'reported', rib: '999780000000000000001754' },
] as const

export function OrgSimulator() {
  return <WithOrg>{(o) => <Simulator o={o} />}</WithOrg>
}
/** A customer's banking app on the left, exactly what the bank's server exchanged with fiQ on the right. */
function Simulator({ o }: { o: Org }) {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('org.simulator'))
  const [key, setKey] = useState<{ value: string; until: number }>()
  const [warning, setWarning] = useState(false)
  const [outcome, setOutcome] = useState<'sent' | 'stopped' | 'held'>()
  const request = (v: { rib: string; amount: string }) => ({ beneficiaryRib: v.rib, amountMad: Number(v.amount) })
  const assess = useMutation({
    meta: { inline: true },
    mutationFn: async (v: { rib: string; amount: string }) => {
      let secret = key && key.until > Date.now() ? key.value : undefined
      if (!secret) {
        const k = await api<NewKey>('POST', `/api/v1/orgs/${o.id}/simulator-key`)
        secret = k.secret
        setKey({ value: secret, until: Date.now() + 14 * 60_000 })
      }
      return api<Transfer>('POST', '/api/trust/v1/transactions/assess', { body: request(v), headers: { 'X-API-Key': secret } })
    },
    onSuccess: (r) => {
      setOutcome(r.decision === 'ALLOW' ? 'sent' : r.decision === 'HOLD' ? 'held' : undefined)
      setWarning(r.decision === 'WARN')
    },
  })
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({
      rib: text('TransactionRequest', 'beneficiaryRib'),
      amount: z.string().superRefine((v, c) => {
        if (!/^\d{1,8}$/.test(v) || Number(v) < 1 || Number(v) > 10_000_000)
          c.addIssue({ code: 'custom', message: issue('simulator.amountRange') })
      }),
    }),
    defaults: { rib: ACCOUNTS[1].rib, amount: '1500' },
    submit: assess.mutateAsync,
  })
  const { errors } = form.formState
  const r = assess.data
  const restart = () => {
    assess.reset()
    setOutcome(undefined)
    setWarning(false)
  }
  const rib = form.watch('rib')
  return (
    <>
      <PageHead scene="simulator" title={t('org.simulator')}>
        {t('simulator.lead')}
      </PageHead>
      <div className="grid items-start gap-5 lg:grid-cols-[24rem_1fr]">
        <section aria-label={t('simulator.phone')} className="rounded-lg border-6 border-ink bg-surface p-5 pb-7">
          <p className="mb-5 text-center font-display font-semibold">{t('simulator.bank')}</p>
          {outcome ? (
            <div className="py-8 text-center" role="status">
              {outcome === 'sent' ? (
                <CircleCheck className="mx-auto size-12 text-safe" aria-hidden />
              ) : outcome === 'held' ? (
                <Hand className="mx-auto size-12 text-danger" aria-hidden />
              ) : (
                <CircleCheck className="mx-auto size-12 text-accent" aria-hidden />
              )}
              <h2 className="mt-4">{t(`simulator.${outcome}`)}</h2>
              <p className="mt-2 text-[0.95rem] text-ink-2">{t(`simulator.${outcome}Detail`)}</p>
              <Button className="mt-6" onClick={restart}>
                {t('simulator.again')}
              </Button>
            </div>
          ) : (
            <form onSubmit={onSubmit} noValidate className="space-y-5">
              <div className="grid gap-2">
                {ACCOUNTS.map((a) => (
                  <button
                    key={a.id}
                    type="button"
                    aria-pressed={rib === a.rib}
                    onClick={() => form.setValue('rib', a.rib, { shouldValidate: true })}
                    className={cx(
                      'rounded-md border px-3.5 py-2.5 text-start',
                      rib === a.rib ? 'border-accent bg-accent-soft' : 'border-line hover:border-ink-2',
                    )}
                  >
                    <span className="block font-semibold">{t(`simulator.${a.id}`)}</span>
                    <span className="text-[0.86rem] text-ink-2">{t(`simulator.${a.id}Detail`)}</span>
                  </button>
                ))}
              </div>
              <Field label={t('kind.RIB')} error={errors.rib}>
                {(a) => <Input {...a} {...form.register('rib')} dir="ltr" inputMode="numeric" className="text-[0.88rem] tabular-nums" />}
              </Field>
              <Field label={t('simulator.amount')} error={errors.amount}>
                {(a) => <Input {...a} {...form.register('amount')} dir="ltr" inputMode="numeric" className="tabular-nums" />}
              </Field>
              <FormError message={errors.root?.message} />
              <Button type="submit" variant="primary" size="lg" className="w-full" loading={pending}>
                {t('simulator.send')}
              </Button>
            </form>
          )}
        </section>
        <section aria-label={t('simulator.server')} className="min-w-0 rounded-lg border border-line bg-surface p-5">
          <h2>{t('simulator.server')}</h2>
          <p className="mt-1 text-ink-2">{t('simulator.serverDetail')}</p>
          <Code className="mt-4">{`POST /api/trust/v1/transactions/assess\nX-API-Key: ${key ? `${key.value.slice(0, 12)}…` : '…'}\n\n${JSON.stringify(request({ rib, amount: form.watch('amount') || '0' }), null, 2)}`}</Code>
          {r ? (
            <>
              <Code className="mt-3">{`200 OK\n\n${JSON.stringify(r, null, 2)}`}</Code>
              <Note className="mt-4">{t(`simulator.decision.${r.decision}`)}</Note>
            </>
          ) : (
            <p className="mt-5 flex items-center gap-2 text-ink-2">
              <ArrowRight className="size-4 rtl:-scale-x-100" aria-hidden />
              {t('simulator.waiting')}
            </p>
          )}
          <p className="mt-4 text-[0.9rem] text-ink-2">{t('simulator.real')}</p>
        </section>
      </div>
      <Dialog
        open={warning}
        onClose={() => {
          setWarning(false)
          setOutcome('stopped')
        }}
        title={t('simulator.warnTitle')}
      >
        <div className="flex gap-4">
          <TriangleAlert className="size-8 shrink-0 text-warn" aria-hidden />
          <div>
            <p>{t('simulator.warnDetail', { amount: f.mad(Number(form.getValues('amount'))) })}</p>
            <p className="mt-2 text-ink-2">{t('simulator.warnAsk')}</p>
          </div>
        </div>
        <div className="mt-6 flex flex-wrap justify-end gap-3">
          <Button
            variant="quiet"
            onClick={() => {
              setWarning(false)
              setOutcome('sent')
            }}
          >
            {t('simulator.anyway')}
          </Button>
          <Button
            variant="primary"
            onClick={() => {
              setWarning(false)
              setOutcome('stopped')
            }}
          >
            {t('simulator.stop')}
          </Button>
        </div>
      </Dialog>
    </>
  )
}
