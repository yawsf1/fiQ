import { useQuery } from '@tanstack/react-query'
import { CircleCheck, CircleX, Loader2 } from 'lucide-react'
import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate, useParams, useSearchParams } from 'react-router'
import { Forbidden, NotFound } from '@/app/NotFound'
import { Button, ButtonLink, Card, Choices, Loaded, Note, PageHead } from '@/design/ui'
import { useAct } from '@/lib/act'
import { api, get, type Payment } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { SESSION, useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'
import { usePlanFeatures, usePlans } from './PricingPage'

export function CheckoutPage() {
  const { plan } = useParams()
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('checkout.title'))
  const me = useMe()!
  const [params] = useSearchParams()
  const orgId = params.get('org')
  const navigate = useNavigate()
  const features = usePlanFeatures()
  const key = useMemo(() => crypto.randomUUID(), [])
  const create = useAct(() => api<Payment>('POST', '/api/v1/billing/checkout', { body: { plan, orgId, idempotencyKey: key } }), {
    onSuccess: (p) => navigate(`/payments/${p.id}${orgId ? `?org=${orgId}` : ''}`, { replace: true }),
  })
  return (
    <Loaded query={usePlans()}>
      {(all) => {
        const p = all.find((x) => x.code === plan && x.priceMad > 0)
        if (!p) return <NotFound />
        const org = me.account?.organizations.find((o) => o.id === orgId)
        // Only an owner spends an organisation's money, and a plan for banks cannot be bought for a person or the reverse.
        if (orgId && org?.role !== 'OWNER') return <Forbidden />
        if ((p.audience === 'ORG') !== Boolean(org)) return <NotFound />
        return (
          <>
            <PageHead scene="coins" title={t('checkout.title')} />
            <Card>
              <div className="flex items-baseline justify-between gap-4">
                <h2>{t(`plan.${p.code}`)}</h2>
                <span className="font-display text-[1.4rem] font-bold">{f.mad(p.priceMad)}</span>
              </div>
              {org && <p className="mt-1 text-ink-2">{t('checkout.forOrg', { name: org.name })}</p>}
              <ul className="mt-4 space-y-1.5 border-t border-line pt-4">
                {features(p).map((x) => (
                  <li key={x}>{x}</li>
                ))}
              </ul>
              <p className="mt-4 text-[0.92rem] text-ink-2">{t('checkout.terms')}</p>
            </Card>
            <Note tone="warn" className="mt-5">
              {t('checkout.simulated')}
            </Note>
            <Button variant="primary" size="lg" className="mt-5" loading={create.isPending} onClick={() => create.mutate()}>
              {t('checkout.continue')}
            </Button>
          </>
        )
      }}
    </Loaded>
  )
}

type Method = 'APPROVED' | 'DECLINED' | 'INSUFFICIENT_FUNDS'
export function PaymentPage() {
  const { id } = useParams()
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('payment.title'))
  const [params] = useSearchParams()
  const org = params.get('org')
  const back = org ? `/org/${org}/billing` : '/settings/billing'
  const [method, setMethod] = useState<Method>('APPROVED')
  const q = useQuery({
    queryKey: ['payment', id],
    queryFn: ({ signal }) => get<Payment>(`/api/v1/billing/payments/${id}`, signal),
    refetchInterval: (s) => (s.state.data?.status === 'PROCESSING' ? 700 : false),
  })
  const refresh = [['payment', id], ['billing'], SESSION]
  const confirm = useAct(() => api('POST', `/api/v1/billing/payments/${id}/confirm`, { body: { method } }), { refresh })
  const cancel = useAct(() => api('POST', `/api/v1/billing/payments/${id}/cancel`), { refresh })
  return (
    <Card>
      <Loaded query={q}>
        {(p) =>
          p.status === 'PENDING' ? (
            <>
              <h1 tabIndex={-1}>{t('payment.title')}</h1>
              <p className="mt-2 text-[1.1rem]">
                {t(`plan.${p.plan}`)} · <strong>{f.mad(p.amountMad)}</strong>
              </p>
              <Note tone="warn" className="my-6">
                {t('payment.simulator')}
              </Note>
              <Choices<Method>
                label={t('payment.outcome')}
                value={method}
                onChange={setMethod}
                options={(['APPROVED', 'DECLINED', 'INSUFFICIENT_FUNDS'] as const).map((m) => ({
                  value: m,
                  title: t(`payment.${m}`),
                  detail: t(`payment.${m}.detail`),
                }))}
              />
              <div className="mt-6 actions">
                <Button variant="primary" size="lg" loading={confirm.isPending} onClick={() => confirm.mutate()}>
                  {t('payment.pay', { amount: f.mad(p.amountMad) })}
                </Button>
                <Button size="lg" variant="quiet" loading={cancel.isPending} onClick={() => cancel.mutate()}>
                  {t('common.cancel')}
                </Button>
              </div>
            </>
          ) : p.status === 'PROCESSING' ? (
            <div role="status" className="flex flex-wrap items-center gap-5">
              <Loader2 className="size-10 animate-spin text-accent" aria-hidden />
              <div>
                <h1>{t('payment.processing')}</h1>
                <p className="mt-1 text-ink-2">{t('payment.processingDetail')}</p>
              </div>
            </div>
          ) : (
            <div role="status">
              {p.status === 'SUCCEEDED' ? (
                <CircleCheck className="size-11 text-safe" aria-hidden />
              ) : (
                <CircleX className="size-11 text-danger" aria-hidden />
              )}
              <h1 className="mt-4">{t(`payment.${p.status}`)}</h1>
              <p className="mt-2 text-ink-2">
                {p.status === 'SUCCEEDED'
                  ? t('payment.active', { plan: t(`plan.${p.plan}`), invoice: p.invoiceNumber })
                  : p.status === 'FAILED'
                    ? t(`payment.${p.failureCode}.detail`)
                    : t('payment.nothing')}
              </p>
              <div className="mt-6 actions">
                <ButtonLink
                  variant="primary"
                  to={p.status === 'SUCCEEDED' ? (org ? `/org/${org}` : '/family') : `/checkout/${p.plan}${org ? `?org=${org}` : ''}`}
                >
                  {t(p.status === 'SUCCEEDED' ? 'payment.go' : 'payment.retry')}
                </ButtonLink>
                <ButtonLink to={back}>{t('payment.billing')}</ButtonLink>
              </div>
            </div>
          )
        }
      </Loaded>
    </Card>
  )
}
