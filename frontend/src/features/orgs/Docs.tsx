import { Check } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { ButtonLink, Code, CopyField, Note, PageHead, Panel, Segmented } from '@/design/ui'
import { useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'
import { Scene } from '@/design/scenes'
import { Compare, Teams } from '../landing/ForBanks'
import { PaymentStory } from '../landing/PaymentStory'
import { WithOrg } from './OrgPages'

const call = (origin: string) => ({
  curl: `curl ${origin}/api/trust/v1/transactions/assess \\
  -H "X-API-Key: $FIQ_API_KEY" \\
  -H "Content-Type: application/json" \\
  -d '{"beneficiaryRib":"999780000000000000001754","amountMad":1500,"payerRef":"customer-417"}'`,
  java: `HttpRequest request = HttpRequest.newBuilder(URI.create("${origin}/api/trust/v1/transactions/assess"))
    .header("X-API-Key", System.getenv("FIQ_API_KEY"))
    .header("Content-Type", "application/json")
    .timeout(Duration.ofSeconds(2))
    .POST(BodyPublishers.ofString("""
        {"beneficiaryRib":"999780000000000000001754","amountMad":1500,"payerRef":"customer-417"}"""))
    .build();`,
  javascript: `const response = await fetch('${origin}/api/trust/v1/transactions/assess', {
  method: 'POST',
  headers: { 'X-API-Key': process.env.FIQ_API_KEY, 'Content-Type': 'application/json' },
  body: JSON.stringify({ beneficiaryRib: '999780000000000000001754', amountMad: 1500, payerRef: 'customer-417' }),
  signal: AbortSignal.timeout(2000),
})`,
})

export function OrgDocs() {
  return <WithOrg>{() => <Docs />}</WithOrg>
}
export function Docs() {
  const { t } = useTranslation()
  useTitle(t('org.docs'))
  const [lang, setLang] = useState<'curl' | 'java' | 'javascript'>('curl')
  const origin = location.origin
  const Section = ({ id, children }: { id: string; children: ReactNode }) => (
    <Panel title={t(`docs.${id}`)} detail={t(`docs.${id}Detail`)} className="mt-5">
      {children}
    </Panel>
  )
  return (
    <>
      <PageHead scene="book" title={t('org.docs')}>
        {t('docs.lead')}
      </PageHead>
      <CopyField value={`${origin}/api/trust/v1`} label={t('docs.base')} />
      <Section id="auth">
        <Code>{'X-API-Key: fiq_…'}</Code>
      </Section>
      <Section id="transfer">
        <div className="mt-4">
          <Segmented
            label={t('docs.language')}
            value={lang}
            onChange={setLang}
            options={[
              { value: 'curl', label: 'cURL' },
              { value: 'java', label: 'Java' },
              { value: 'javascript', label: 'JavaScript' },
            ]}
          />
        </div>
        <Code className="mt-3">{call(origin)[lang]}</Code>
        <Code className="mt-3">{`{
  "id": "7f0c…",
  "decision": "HOLD",
  "verdict": "CONFIRMED_CAMPAIGN",
  "beneficiary": "999 *** *** 53",
  "score": 0.95,
  "reasons": [
    { "code": "REPORTED", "reports": 14, "campaign": null, "payers": null, "banks": null },
    { "code": "VERIFIED_CAMPAIGN", "reports": null, "campaign": "…", "payers": null, "banks": null }
  ],
  "advice": "…",
  "checkedAt": "2026-01-01T10:00:00Z"
}`}</Code>
        <dl className="mt-4 divide-y divide-line">
          {(['ALLOW', 'WARN', 'HOLD'] as const).map((d) => (
            <div key={d} className="grid gap-x-5 py-2.5 sm:grid-cols-[7rem_1fr]">
              <dt>
                <code className="ltr-data font-semibold">{d}</code>
              </dt>
              <dd className="text-ink-2">{t(`simulator.decision.${d}`)}</dd>
            </div>
          ))}
        </dl>
      </Section>
      <Section id="check">
        <Code>{`POST /api/trust/v1/checks
{ "type": "PHONE", "value": "0600000000" }   // URL · DOMAIN · PHONE · RIB`}</Code>
      </Section>
      <Section id="network">
        <Code>{`"reasons": [{ "code": "UNUSUAL_PAYMENTS", "payers": 3, "banks": 3 }]

GET /api/trust/v1/alerts
{ "items": [{ "subject": "999 780 •••• 4821", "verdict": "HIGH_RISK",
    "payments": 1, "amountMad": 1200, "lastPaidAt": "…" }], "total": 1 }`}</Code>
      </Section>
      <Section id="usage">
        <Code>{`GET /api/trust/v1/usage
{ "used": 128, "quota": 5000 }`}</Code>
      </Section>
      <Section id="errors">
        <Code>{`{ "error": { "code": "QUOTA_EXCEEDED", "messageKey": "error.quotaExceeded",
    "message": "…", "status": 429, "traceId": "…", "fieldErrors": [] } }`}</Code>
        <dl className="mt-4 divide-y divide-line">
          {[
            ['401', 'INVALID_API_KEY'],
            ['403', 'MISSING_SCOPE'],
            ['422', 'VALIDATION_FAILED'],
            ['429', 'RATE_LIMITED'],
            ['429', 'QUOTA_EXCEEDED'],
            ['503', 'SERVICE_UNAVAILABLE'],
          ].map(([s, c]) => (
            <div key={c} className="grid gap-x-5 py-2.5 sm:grid-cols-[16rem_1fr]">
              <dt>
                <code className="ltr-data font-semibold">
                  {s} {c}
                </code>
              </dt>
              <dd className="text-ink-2">{t(`docs.error.${c}`)}</dd>
            </div>
          ))}
        </dl>
      </Section>
      <Note tone="warn" className="mt-5">
        <strong className="block font-semibold">{t('docs.fail')}</strong>
        {t('docs.failDetail')}
      </Note>
      <p className="mt-5">
        <a className="link" href="/api/docs/trust">
          {t('docs.openapi')}
        </a>
      </p>
    </>
  )
}
export function BusinessPage() {
  const { t } = useTranslation()
  useTitle(t('nav.business'))
  const me = useMe()
  return (
    <>
      <div className="grid items-center gap-x-12 gap-y-10 xl:grid-cols-[1fr_1.12fr]">
        <div>
          <h1 tabIndex={-1} className="text-[clamp(1.9rem,1.3rem+2.2vw,2.9rem)]">
            {t('business.title')}
          </h1>
          <p className="mt-4 text-[1.08rem] text-ink-2">{t('business.lead')}</p>
          <div className="mt-7 actions">
            <ButtonLink variant="primary" size="lg" to={me ? '/orgs/new' : '/register'}>
              {t('business.start')}
            </ButtonLink>
            <ButtonLink size="lg" to="/pricing">
              {t('nav.pricing')}
            </ButtonLink>
          </div>
        </div>
        <PaymentStory />
      </div>
      <ol className="mt-14 grid divide-line rounded-lg border border-line bg-surface max-md:divide-y md:grid-cols-3 md:divide-x rtl:md:divide-x-reverse">
        {(
          [
            ['customer', 'simulator'],
            ['question', 'network'],
            ['decision', 'gate'],
          ] as const
        ).map(([s, scene], i) => (
          <li key={s} className="p-6">
            <div className="flex items-end justify-between">
              <span className="grid size-9 place-items-center self-start rounded-sm bg-accent-soft font-display font-bold text-accent">
                {i + 1}
              </span>
              <Scene name={scene} className="h-36" />
            </div>
            <h2 className="mt-4 text-[1.1rem]">{t(`business.${s}`)}</h2>
            <p className="mt-1.5 text-ink-2">{t(`business.${s}Detail`)}</p>
          </li>
        ))}
      </ol>
      <Compare className="mt-14" />
      <Teams className="mt-14" />
      <Panel title={t('business.promise')} className="mt-14">
        <ul className="grid gap-x-10 gap-y-4 sm:grid-cols-2">
          {[1, 2, 3, 4].map((n) => (
            <li key={n} className="flex items-start gap-3">
              <Check className="mt-0.5 size-5 shrink-0 text-safe" aria-hidden /> {t(`business.promise${n}`)}
            </li>
          ))}
        </ul>
      </Panel>
      <div className="mt-14 border-t border-line pt-10">
        <Docs />
      </div>
    </>
  )
}
