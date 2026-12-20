import { useQuery } from '@tanstack/react-query'
import { Check } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router'
import { cx } from '@/design/cx'
import { ButtonLink, Loaded, Note, Panel, Segmented } from '@/design/ui'
import { get, type Plan } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'

export function usePlans() {
  return useQuery({
    queryKey: ['public', 'plans'],
    queryFn: ({ signal }) => get<Plan[]>('/api/v1/public/plans', signal),
    staleTime: 3_600_000,
  })
}
export function usePlanFeatures() {
  const { t } = useTranslation()
  const f = useFormat()
  return (p: Plan) =>
    p.audience === 'USER'
      ? [t('plan.checks', { n: f.number(p.dailyChecks) }), t('plan.family', { n: p.familySeats }), t('plan.userAll')]
      : [t('plan.calls', { n: f.number(p.monthlyCalls) }), t('plan.seats', { n: p.orgSeats }), t('plan.orgAll')]
}
export function PricingPage() {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('nav.pricing'))
  const me = useMe()
  const plans = usePlans()
  const features = usePlanFeatures()
  const [params, setParams] = useSearchParams()
  const who = params.get('for') === 'business' ? 'ORG' : 'USER'
  const ownOrg = me?.account?.organizations.find((o) => o.role === 'OWNER')
  const current = who === 'USER' ? me?.account?.entitlements.plan : ownOrg?.plan
  const target = (p: Plan) => {
    if (p.priceMad === 0) return me ? (who === 'USER' ? '/check' : ownOrg ? `/org/${ownOrg.id}` : '/orgs/new') : '/register'
    if (!me) return '/register'
    return who === 'USER' ? `/checkout/${p.code}` : ownOrg ? `/checkout/${p.code}?org=${ownOrg.id}` : '/orgs/new'
  }
  return (
    <>
      <div className="flex flex-wrap items-end justify-between gap-x-8 gap-y-5">
        <div className="max-w-2xl">
          <h1 tabIndex={-1}>{t('pricing.title')}</h1>
          <p className="mt-1.5 text-ink-2">{t('pricing.lead')}</p>
        </div>
        <Segmented
          label={t('pricing.for')}
          value={who}
          onChange={(w) => setParams(w === 'ORG' ? { for: 'business' } : {}, { replace: true })}
          options={[
            { value: 'USER', label: t('pricing.people') },
            { value: 'ORG', label: t('pricing.orgs') },
          ]}
        />
      </div>
      <Loaded query={plans}>
        {(all) => {
          const list = all.filter((p) => p.audience === who)
          return (
            <ul className={cx('mt-6 grid gap-5 sm:grid-cols-2', who === 'ORG' && 'xl:grid-cols-4')}>
              {list.map((p) => {
                const main = p.code === 'FAMILY' || p.code === 'STARTER'
                return (
                  <li
                    key={p.code}
                    className={cx(
                      'flex flex-col rounded-lg border p-6',
                      main ? 'border-band bg-band text-on-band' : 'border-line bg-surface',
                    )}
                  >
                    <h2 className="text-[1.2rem]">{t(`plan.${p.code}`)}</h2>
                    <p className={cx('mt-1 min-h-12 text-[0.94rem]', !main && 'text-ink-2')}>{t(`plan.${p.code}.for`)}</p>
                    <p className="mt-4">
                      <span className="font-display text-[1.8rem] font-semibold leading-none">
                        {p.custom ? t('plan.custom') : f.mad(p.priceMad)}
                      </span>
                      {p.priceMad > 0 && <span className="ms-1.5 text-[0.94rem]">{t('plan.month')}</span>}
                    </p>
                    <ul className="mb-7 mt-5 space-y-2.5 text-[0.95rem]">
                      {features(p).map((x) => (
                        <li key={x} className="flex gap-2.5">
                          <Check className="mt-1 size-4 shrink-0" strokeWidth={3} aria-hidden />
                          {x}
                        </li>
                      ))}
                    </ul>
                    <div className="mt-auto">
                      {p.custom ? (
                        <p className="text-[0.9rem] text-ink-2">{t('plan.ENTERPRISE.note')}</p>
                      ) : current === p.code ? (
                        <p className="min-h-11 py-2.5 font-semibold">{t('plan.current')}</p>
                      ) : (
                        <ButtonLink to={target(p)} variant={main ? 'secondary' : p.priceMad ? 'primary' : 'secondary'} className="w-full">
                          {t(p.priceMad ? 'plan.choose' : 'plan.start')}
                        </ButtonLink>
                      )}
                    </div>
                  </li>
                )
              })}
            </ul>
          )
        }}
      </Loaded>
      <Note className="mt-5">{t('pricing.demo')}</Note>
      <Panel title={t('pricing.questions')} flush className="mt-5">
        {[1, 2, 3, 4].map((n) => (
          <details key={n} className="border-b border-line px-5 py-3.5 last:border-0">
            <summary className="font-semibold">{t(`pricing.q${n}`)}</summary>
            <p className="mt-2 text-ink-2">{t(`pricing.a${n}`)}</p>
          </details>
        ))}
      </Panel>
    </>
  )
}
