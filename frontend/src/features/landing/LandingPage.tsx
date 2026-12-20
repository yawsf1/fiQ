import { useQuery } from '@tanstack/react-query'
import { ArrowRight } from 'lucide-react'
import { useEffect, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { useLocation } from 'react-router'
import { cx } from '@/design/cx'
import { ISLANDS, Medina } from '@/design/Medina'
import { Rooster } from '@/design/Rooster'
import { Badge, ButtonLink, Code, DemoTag } from '@/design/ui'
import { get, type Network, type Radar } from '@/lib/api'
import type { Shared } from '@/lib/device'
import { useFormat } from '@/lib/format'
import { useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'
import { SAMPLES } from '../check/kinds'
import { OnYourPhone } from './OnYourPhone'
import { QuickCheck } from '../check/QuickCheck'
import { RegionMap } from '../radar/RegionMap'
import { FraudInMorocco } from './FraudInMorocco'
import { Neighbourhood } from './Neighbourhood'
import { PaymentStory } from './PaymentStory'

/** The payment is stopped first, the rest follows; every section answers "and then?" and ends with the way to the next page. */
export function LandingPage() {
  const { t } = useTranslation()
  const me = useMe()
  useTitle(t('landing.tab'))
  const [shared] = useState((useLocation().state as { shared?: Shared } | null)?.shared)
  const [draft, setDraft] = useState(shared?.text ?? '')
  useEffect(() => {
    if (!shared) return
    history.replaceState({ ...history.state, usr: null }, '')
    document.getElementById('check')?.scrollIntoView({ block: 'center' })
  }, [shared])
  const tryIt = (text: string) => {
    setDraft(text)
    document.getElementById('check')?.scrollIntoView({ behavior: 'smooth', block: 'center' })
  }
  return (
    <>
      <section className="iso-grid frame-pad grid items-center gap-x-12 gap-y-10 border-b border-line py-12 sm:py-16 xl:grid-cols-[1fr_1.12fr]">
        <div>
          <h1 className="display">{t('landing.title')}</h1>
          <p className="mt-5 max-w-xl text-[1.1rem] text-ink-2">{t('landing.lead')}</p>
          <p className="hand mt-2">{t('landing.word')}</p>
          <div className="mt-7 actions">
            <ButtonLink to="/#check" variant="primary" size="lg">
              {t('nav.check')}
            </ButtonLink>
            <ButtonLink to="/business" size="lg">
              {t('landing.forBanks')}
              <ArrowRight className="size-4 rtl:-scale-x-100" aria-hidden />
            </ButtonLink>
            <OnYourPhone />
          </div>
        </div>
        <PaymentStory />
      </section>
      <Figures />
      <FraudInMorocco />

      <section className="frame-pad grid gap-x-14 gap-y-8 border-b border-line py-16 sm:py-20 lg:grid-cols-[1fr_1.2fr]">
        <div className="flex flex-col">
          <h2 className={BIG}>{t('landing.check')}</h2>
          <p className="mt-4 max-w-lg text-[1.05rem] text-ink-2">{t('landing.checkLead')}</p>
          <Medina
            size={3}
            buildings={ISLANDS[0]!.buildings}
            title=""
            className="mt-auto w-72 max-lg:hidden"
            waves={[{ x: 2, y: 1, reach: 0.5 }]}
          />
        </div>
        <QuickCheck value={draft} onChange={setDraft} shared={shared} />
      </section>

      <section className="border-b border-line bg-surface">
        <div className="frame-pad grid gap-x-14 gap-y-4 pb-10 pt-16 sm:pt-20 lg:grid-cols-2">
          <h2 className={BIG}>{t('landing.alone')}</h2>
          <p className="max-w-xl text-[1.05rem] text-ink-2">{t('landing.aloneLead')}</p>
        </div>
        <ul className="grid grid-cols-2 gap-px border-t border-line bg-line lg:grid-cols-5">
          {ISLANDS.map((i) => (
            <li
              key={i.key}
              className="bg-surface p-4 text-center max-lg:last:col-span-2 max-lg:last:[&>svg]:mx-auto max-lg:last:[&>svg]:w-1/2 sm:p-5"
            >
              <Medina size={3} buildings={i.buildings} title="" waves={[{ x: 1, y: 2, reach: 0.5 }]} />
              <p className="mt-3 font-semibold">{t(`island.${i.key}`)}</p>
              <p className="hand text-[1.1rem]">{t(`island.${i.key}.quote`)}</p>
            </li>
          ))}
        </ul>
      </section>

      <section className="iso-grid frame-pad border-b border-line py-16 sm:py-20">
        <div className="mx-auto mb-4 max-w-2xl text-center">
          <h2 className={BIG}>{t('landing.together')}</h2>
          <p className="mt-4 text-[1.05rem] text-ink-2">{t('landing.togetherLead')}</p>
        </div>
        <Neighbourhood />
      </section>

      <section className="overflow-hidden border-b border-line bg-band py-14 text-on-band">
        <div className="frame-pad grid gap-x-14 gap-y-3 lg:grid-cols-2">
          <h2 className="text-[clamp(1.4rem,1.1rem+1.3vw,2rem)]">{t('landing.languages')}</h2>
          <p className="max-w-xl">
            {t('landing.languagesLead')} {t('landing.languagesNote')}
          </p>
        </div>
        <div className="mt-8 flex flex-col gap-3" dir="ltr">
          {[0, 1].map((row) => (
            <div key={row} className={cx('marquee', row === 1 && 'reverse')}>
              {[...BUBBLES, ...BUBBLES]
                .filter((_, i) => i % 2 === row)
                .map((b, i, all) => {
                  const copy = i >= all.length / 2
                  return (
                    <button
                      key={i}
                      type="button"
                      tabIndex={copy ? -1 : 0}
                      aria-hidden={copy || undefined}
                      dir="auto"
                      onClick={() => tryIt(b)}
                      className="w-[min(20rem,78vw)] shrink-0 rounded-md bg-surface px-4 py-3 text-start text-[0.92rem] leading-snug text-ink transition-colors hover:bg-saffron hover:text-on-saffron"
                    >
                      {b}
                    </button>
                  )
                })}
            </div>
          ))}
        </div>
      </section>

      <RadarPanel />

      <div className="grid border-b border-line lg:grid-cols-2 lg:divide-x lg:divide-line rtl:lg:divide-x-reverse">
        <Feature
          title={t('landing.family')}
          text={t('landing.familyLead')}
          to={me ? '/family' : '/register'}
          link={t('landing.familyLink')}
          note={t('landing.familyNote')}
        >
          <div className="space-y-2.5" aria-hidden="true">
            {(['NONE', 'SUMMARY', 'FULL'] as const).map((l, i) => (
              <div
                key={l}
                className={cx(
                  'flex items-center gap-3.5 rounded-md border px-4 py-3',
                  i === 1 ? 'border-accent bg-accent-soft' : 'border-line bg-surface',
                )}
              >
                <span
                  className={cx(
                    'grid size-5 shrink-0 place-items-center rounded-full border-2',
                    i === 1 ? 'border-accent' : 'border-ink-2',
                  )}
                >
                  {i === 1 && <span className="size-2.5 rounded-full bg-accent" />}
                </span>
                <span>
                  <span className="block font-semibold leading-snug">{t(`consent.${l}.title`)}</span>
                  <span className="block text-[0.88rem] leading-snug text-ink-2">{t(`consent.${l}.detail`)}</span>
                </span>
              </div>
            ))}
          </div>
        </Feature>
        <Feature title={t('landing.aid')} text={t('landing.aidLead')} to="/first-aid" link={t('landing.aidLink')}>
          <ol className="space-y-2.5" aria-hidden="true">
            {[1, 2, 3].map((n) => (
              <li key={n} className="flex items-center gap-4 rounded-md border border-line bg-surface px-4 py-3">
                <span className="grid size-8 shrink-0 place-items-center rounded-sm bg-saffron font-display font-bold text-on-saffron">
                  {n}
                </span>
                <span className="font-medium leading-snug">{t(`landing.aid${n}`)}</span>
              </li>
            ))}
          </ol>
        </Feature>
      </div>

      <section className="frame-pad grid items-center gap-x-14 gap-y-8 border-b border-line bg-surface py-16 sm:py-20 lg:grid-cols-2">
        <div>
          <h2 className={BIG}>{t('landing.business')}</h2>
          <p className="mt-4 max-w-lg text-[1.05rem] text-ink-2">{t('landing.businessLead')}</p>
          <ButtonLink to="/business" className="mt-6">
            {t('landing.businessLink')}
            <ArrowRight className="size-4 rtl:-scale-x-100" aria-hidden />
          </ButtonLink>
        </div>
        <Code>{`POST /api/trust/v1/transactions/assess
{ "beneficiaryRib": "999 780 …", "amountMad": 1500 }

200 OK
{ "decision": "WARN",
  "verdict": "CAUTION",
  "reasons": [{ "code": "UNUSUAL_PAYMENTS",
                "payers": 3, "banks": 3 }] }`}</Code>
      </section>

      <section className="iso-grid frame-pad grid items-center gap-x-12 gap-y-6 py-16 sm:grid-cols-[auto_1fr] sm:py-20">
        <Rooster mood="crow" className="w-40" />
        <div>
          <h2 className={BIG}>{t('landing.close')}</h2>
          {!me && (
            <>
              <ButtonLink to="/register" variant="primary" size="lg" className="mt-6 max-sm:w-full">
                {t('landing.join')}
              </ButtonLink>
              <p className="mt-3 text-ink-2">{t('landing.joinNote')}</p>
            </>
          )}
        </div>
      </section>
    </>
  )
}
const BIG = 'text-[clamp(1.6rem,1.15rem+1.7vw,2.5rem)]'

/** What the platform has seen so far. Read every few seconds, so a payment made on stage moves the figures. */
function Figures() {
  const { t } = useTranslation()
  const f = useFormat()
  const { data } = useQuery({
    queryKey: ['public', 'network'],
    queryFn: ({ signal }) => get<Network>('/api/v1/public/network', signal),
    refetchInterval: 10_000,
  })
  const items = [
    ['payments', data && f.number(data.payments)],
    ['banks', data && f.number(data.banks)],
    ['held', data && f.mad(data.heldAmountMad)],
    ['alerts', data && f.number(data.alerts)],
  ] as const
  return (
    <section aria-label={t('figures.title')} className="border-b border-line bg-surface">
      <dl className="grid grid-cols-2 gap-px bg-line lg:grid-cols-4">
        {items.map(([k, v]) => (
          <div key={k} className="flex flex-col-reverse justify-end bg-surface px-(--frame-pad) py-6">
            <dt className="mt-1 text-[0.9rem] leading-snug text-ink-2">{t(`figures.${k}`)}</dt>
            <dd className="font-display whitespace-nowrap text-[clamp(0.98rem,0.5rem+2.2vw,1.9rem)] font-semibold tabular-nums">
              {v ?? '—'}
            </dd>
          </div>
        ))}
      </dl>
      {data && data.live < data.payments && (
        <p className="frame-pad flex flex-wrap items-center gap-x-3 gap-y-1 border-t border-line py-2.5 text-[0.86rem] text-ink-2">
          <DemoTag /> {t('figures.demo')}
        </p>
      )}
    </section>
  )
}

const BUBBLES = [
  SAMPLES[0].text,
  SAMPLES[1].text,
  SAMPLES[2].text,
  'CIH BANK : votre compte sera suspendu. Confirmez votre code : http://cih-verification.click',
  'مبروك! ربحتي 20.000 درهم من عند إنوي. جاوب بالكود لي غادي يوصلك باش تاخد الجائزة ديالك',
  'Khdma mn dar 500dh f nhar, khass ghir tkhelless 200dh dyal l inscription 9bel',
  'CNSS: عندك تعويض ديال 2400 درهم، دخل المعلومات ديال لاكارط هنا: cnss-tawid.xyz',
  'Investissez 1000 DH et recevez 5000 DH garantis en 7 jours. Places limitées, écrivez vite',
]

function Feature({
  title,
  text,
  to,
  link,
  note,
  children,
}: {
  title: string
  text: string
  to: string
  link: string
  note?: string
  children: ReactNode
}) {
  return (
    <section className="frame-pad flex flex-col py-16 max-lg:border-b max-lg:border-line max-lg:last:border-0">
      <h2 className="text-[clamp(1.4rem,1.1rem+1.2vw,2rem)]">{title}</h2>
      <p className="mt-3 max-w-lg text-ink-2">{text}</p>
      {note && <p className="hand mt-2">{note}</p>}
      <div className="my-7">{children}</div>
      <div className="mt-auto">
        <ButtonLink to={to}>
          {link}
          <ArrowRight className="size-4 rtl:-scale-x-100" aria-hidden />
        </ButtonLink>
      </div>
    </section>
  )
}

function RadarPanel() {
  const { t } = useTranslation()
  const f = useFormat()
  const { data } = useQuery({
    queryKey: ['public', 'radar', '1095', 'ALL', false],
    queryFn: ({ signal }) => get<Radar>('/api/v1/public/radar?days=1095&source=ALL', signal),
  })
  return (
    <section className="frame-pad border-b border-line py-16 sm:py-20">
      <div className="mb-8 flex flex-wrap items-end justify-between gap-6">
        <div className="max-w-2xl">
          <h2 className={BIG}>{t('landing.radar')}</h2>
          <p className="mt-4 text-[1.05rem] text-ink-2">{t('landing.radarLead')}</p>
        </div>
        <ButtonLink to="/radar">
          {t('landing.radarLink')}
          <ArrowRight className="size-4 rtl:-scale-x-100" aria-hidden />
        </ButtonLink>
      </div>
      <div className="rounded-lg border border-line bg-surface p-5 sm:p-8">
        {data ? (
          <>
            <div className="mb-2 flex flex-wrap items-center gap-3">
              <Badge>{t('radar.reports', { count: data.reports, n: f.number(data.reports) })}</Badge>
              <Badge>{t('radar.years', { count: 3 })}</Badge>
              {data.demoReports > 0 && <DemoTag />}
            </div>
            <RegionMap regions={data.regions} />
          </>
        ) : (
          <div className="skeleton h-96" />
        )}
      </div>
    </section>
  )
}
