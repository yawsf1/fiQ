import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Badge, Button, ButtonLink, Card, Confirm, Loaded, Note, Panel, Table } from '@/design/ui'
import { useAct } from '@/lib/act'
import { api, get, query, type Billing, type Payment } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { SESSION } from '@/lib/session'
import { usePlanFeatures, usePlans } from './PricingPage'

const TONE: Record<string, 'safe' | 'danger' | 'warn' | 'neutral'> = {
  SUCCEEDED: 'safe',
  FAILED: 'danger',
  PENDING: 'warn',
  PROCESSING: 'warn',
}

/** The same panel bills a person or an organisation. Only owners can spend; the server enforces it, `canPay` hides what would fail. */
export function BillingPanel({ orgId, canPay = true }: { orgId?: string; canPay?: boolean }) {
  const { t } = useTranslation()
  const f = useFormat()
  const features = usePlanFeatures()
  const plans = usePlans()
  const [now] = useState(() => Date.now())
  const q = useQuery({
    queryKey: ['billing', orgId ?? 'me'],
    queryFn: ({ signal }) => get<Billing>(`/api/v1/billing${query({ orgId })}`, signal),
  })
  const refresh = [['billing'], SESSION, ['family']]
  const change = useAct(
    (v: { action: string; plan?: string }) => api('POST', `/api/v1/billing/subscription/${v.action}${query({ orgId, plan: v.plan })}`),
    { done: 'common.saved', refresh },
  )
  const refund = useAct((id: string) => api('POST', `/api/v1/billing/payments/${id}/refund`), { done: 'billing.refunded', refresh })
  return (
    <Loaded query={q}>
      {(b) => {
        const s = b.subscription as Billing['subscription'] | null
        const upgrades = (plans.data ?? []).filter((p) => p.audience === b.plan.audience && !p.custom && p.priceMad > b.plan.priceMad)
        const lower = (plans.data ?? []).filter((p) => p.audience === b.plan.audience && p.priceMad > 0 && p.priceMad < b.plan.priceMad)
        const latest = b.payments.find((p) => p.status === 'SUCCEEDED')
        return (
          <div className="space-y-5">
            <Card>
              <div className="flex flex-wrap items-start justify-between gap-5">
                <div>
                  <h2>{t('billing.plan', { plan: t(`plan.${b.plan.code}`) })}</h2>
                  <p className="mt-1 text-ink-2">{features(b.plan).slice(0, 2).join(' · ')}</p>
                  {s && (
                    <p className="mt-3">
                      {s.status === 'CANCELLING'
                        ? t('billing.ends', { date: f.date(s.currentPeriodEnd) })
                        : s.nextPlan
                          ? t('billing.switches', { plan: t(`plan.${s.nextPlan}`), date: f.date(s.currentPeriodEnd) })
                          : t('billing.renews', { date: f.date(s.currentPeriodEnd), amount: f.mad(b.plan.priceMad) })}
                    </p>
                  )}
                </div>
                {canPay && upgrades[0] && (
                  <ButtonLink variant="primary" to={`/checkout/${upgrades[0].code}${query({ org: orgId })}`}>
                    {t('billing.upgrade', { plan: t(`plan.${upgrades[0].code}`) })}
                  </ButtonLink>
                )}
              </div>
              {!canPay && <Note className="mt-4">{t('billing.ownerOnly')}</Note>}
              {canPay && s && (
                <div className="mt-5 flex flex-wrap gap-2 border-t border-line pt-5">
                  {s.status === 'CANCELLING' ? (
                    <Button size="sm" loading={change.isPending} onClick={() => change.mutate({ action: 'resume' })}>
                      {t('billing.resume')}
                    </Button>
                  ) : (
                    <>
                      {!s.nextPlan &&
                        lower.map((p) => (
                          <Button
                            key={p.code}
                            size="sm"
                            loading={change.isPending}
                            onClick={() => change.mutate({ action: 'downgrade', plan: p.code })}
                          >
                            {t('billing.downgrade', { plan: t(`plan.${p.code}`) })}
                          </Button>
                        ))}
                      <Confirm
                        title={t('billing.cancelTitle')}
                        action={t('billing.cancel')}
                        onConfirm={() => change.mutateAsync({ action: 'cancel' })}
                        trigger={(open) => (
                          <Button size="sm" variant="quiet" onClick={open}>
                            {t('billing.cancel')}
                          </Button>
                        )}
                      >
                        {t('billing.cancelDetail', { date: f.date(s.currentPeriodEnd) })}
                      </Confirm>
                    </>
                  )}
                  <Button
                    size="sm"
                    variant="quiet"
                    loading={change.isPending}
                    onClick={() => change.mutate({ action: 'simulate-renewal' })}
                  >
                    {t('billing.simulate')}
                  </Button>
                </div>
              )}
            </Card>
            <Panel title={t('billing.payments')} detail={t('billing.demo')} flush>
              {b.payments.length === 0 ? (
                <p className="p-5">{t('billing.none')}</p>
              ) : (
                <Table<Payment>
                  caption={t('billing.payments')}
                  rows={b.payments}
                  id={(p) => p.id}
                  columns={[
                    {
                      key: 'what',
                      head: t('billing.what'),
                      main: true,
                      cell: (p) => `${t(`plan.${p.plan}`)} · ${t(`billing.reason.${p.reason}`)}`,
                    },
                    { key: 'when', head: t('billing.date'), cell: (p) => f.date(p.createdAt) },
                    {
                      key: 'invoice',
                      head: t('billing.invoice'),
                      cell: (p) => (p.invoiceNumber ? <span className="ltr-data">{p.invoiceNumber}</span> : '—'),
                    },
                    {
                      key: 'status',
                      head: t('billing.status'),
                      cell: (p) =>
                        p.status === 'PENDING' && canPay ? (
                          <ButtonLink size="sm" to={`/payments/${p.id}${query({ org: orgId })}`}>
                            {t('billing.finish')}
                          </ButtonLink>
                        ) : (
                          <Badge tone={TONE[p.status] ?? 'neutral'}>{t(`paymentStatus.${p.status}`)}</Badge>
                        ),
                    },
                    {
                      key: 'amount',
                      head: t('billing.amount'),
                      end: true,
                      cell: (p) => (
                        <span className="inline-flex items-center gap-3 tabular-nums">
                          {f.mad(p.amountMad)}
                          {canPay && p.id === latest?.id && s && now - new Date(p.settledAt).getTime() < 14 * 86_400_000 && (
                            <Confirm
                              title={t('billing.refundTitle')}
                              action={t('billing.refund')}
                              onConfirm={() => refund.mutateAsync(p.id)}
                              trigger={(open) => (
                                <Button size="sm" variant="quiet" onClick={open}>
                                  {t('billing.refund')}
                                </Button>
                              )}
                            >
                              {t('billing.refundDetail')}
                            </Confirm>
                          )}
                        </span>
                      ),
                    },
                  ]}
                />
              )}
            </Panel>
          </div>
        )
      }}
    </Loaded>
  )
}
