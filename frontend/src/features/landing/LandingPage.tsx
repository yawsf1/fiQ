import { useQuery } from '@tanstack/react-query'
import { ArrowRight } from 'lucide-react'
import { lazy, Suspense, useEffect, useRef, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useLocation } from 'react-router'
import { cx } from '@/design/cx'
import { Rooster } from '@/design/Rooster'
import { Scene } from '@/design/scenes'
import type { World } from '@/design/tints'
import { Badge, ButtonLink, Code, DemoTag } from '@/design/ui'
import { get, type Network, type Radar } from '@/lib/api'
import type { Shared } from '@/lib/device'
import { useFormat } from '@/lib/format'
import { useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'
import { SAMPLES } from '../check/kinds'
import { OnYourPhone } from './OnYourPhone'
import { RegionMap } from '../radar/RegionMap'
import { Compare, Teams } from './ForBanks'
import { FraudInMorocco } from './FraudInMorocco'
import { Neighbourhood } from './Neighbourhood'
import { PaymentIntro } from './PaymentStory'

/** Its form brings the validation library, which nothing above it needs. */
const QuickCheck = lazy(() => import('../check/QuickCheck').then((m) => ({ default: m.QuickCheck })))

/** Banks first: what they cannot see, what fiQ adds, what each team gets. Then their customers, whose reports feed the same network. */
export function LandingPage() {
  const { t } = useTranslation()
  const me = useMe()
  useTitle(t('landing.tab'))
  const [shared] = useState((useLocation().state as { shared?: Shared } | null)?.shared)
  const { near, ref: form } = useNear()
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
      <PaymentIntro>
        <h1 className="display">{t('landing.title')}</h1>
        <p className="mt-5 max-w-xl text-[1.1rem] text-ink-2">{t('landing.lead')}</p>
        <p className="hand mt-2">{t('landing.word')}</p>
        <div className="mt-7 actions">
          <ButtonLink to={me ? '/orgs/new' : '/register'} variant="primary" size="lg">
            {t('landing.equip')}
          </ButtonLink>
          <ButtonLink to="/business" size="lg">
            {t('landing.howBanks')}
            <ArrowRight className="size-4 rtl:-scale-x-100" aria-hidden />
          </ButtonLink>
          <OnYourPhone />
        </div>
        <p className="mt-5 text-ink-2">
          {t('landing.person')}{' '}
          <Link to="/#check" className="link">
            {t('nav.check')}
          </Link>
        </p>
      </PaymentIntro>
      <Figures />
      <Compare className="frame-pad border-b border-line py-16 sm:py-20" />
      <Teams className="iso-grid frame-pad border-b border-line py-16 sm:py-20" />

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

      <FraudInMorocco />

      <section className="border-b border-line bg-band text-on-band">
        <div className="frame-pad grid items-center gap-x-14 gap-y-4 py-14 lg:grid-cols-[1.3fr_1fr]">
          <div>
            <h2 className={BIG}>{t('landing.customers')}</h2>
            <p className="mt-4 max-w-xl text-[1.05rem]">{t('landing.customersLead')}</p>
          </div>
          <Scene name="radar" className="mx-auto h-60 max-lg:hidden" />
        </div>
      </section>
      <section className="frame-pad grid gap-x-14 gap-y-8 border-b border-line py-16 sm:py-20 lg:grid-cols-[1fr_1.2fr]">
        <div className="flex flex-col">
          <h2 className={BIG}>{t('landing.check')}</h2>
          <p className="mt-4 max-w-lg text-[1.05rem] text-ink-2">{t('landing.checkLead')}</p>
          <Scene name="check" className="mt-auto w-80 max-lg:hidden" />
        </div>
        <div id="check" ref={form} className="min-h-[31rem] scroll-mt-20">
          {near && (
            <Suspense fallback={<div className="skeleton h-[31rem]" />}>
              <QuickCheck value={draft} onChange={setDraft} shared={shared} />
            </Suspense>
          )}
        </div>
      </section>

      <section className="later border-b border-line bg-surface">
        <div className="frame-pad grid gap-x-14 gap-y-4 pb-10 pt-16 sm:pt-20 lg:grid-cols-2">
          <h2 className={BIG}>{t('landing.alone')}</h2>
          <p className="max-w-xl text-[1.05rem] text-ink-2">{t('landing.aloneLead')}</p>
        </div>
        <ul className="grid grid-cols-2 gap-px border-t border-line bg-line lg:grid-cols-5">
          {CHANNELS.map(([key, scene]) => (
            <li key={key} className="bg-surface p-4 text-center max-lg:last:col-span-2 sm:p-5">
              <Scene name={scene} className="mx-auto h-44" />
              <p className="mt-3 font-semibold">{t(`island.${key}`)}</p>
              <p className="hand text-[1.1rem]">{t(`island.${key}.quote`)}</p>
            </li>
          ))}
        </ul>
      </section>

      <section className="later iso-grid frame-pad border-b border-line py-16 sm:py-20">
        <div className="mx-auto mb-4 max-w-2xl text-center">
          <h2 className={BIG}>{t('landing.together')}</h2>
          <p className="mt-4 text-[1.05rem] text-ink-2">{t('landing.togetherLead')}</p>
        </div>
        <Neighbourhood />
      </section>

      <section className="later overflow-hidden border-b border-line bg-band py-14 text-on-band">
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
          scene="family"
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
        <Feature title={t('landing.aid')} text={t('landing.aidLead')} to="/first-aid" link={t('landing.aidLink')} scene="aid">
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

      <section className="iso-grid frame-pad grid items-center gap-x-12 gap-y-6 py-16 sm:grid-cols-[auto_1fr] sm:py-20">
        <Rooster mood="crow" className="w-40" />
        <div>
          <h2 className={BIG}>{t('landing.close')}</h2>
          {!me && (
            <>
              <div className="actions mt-6">
                <ButtonLink to="/register" variant="primary" size="lg">
                  {t('landing.equip')}
                </ButtonLink>
                <ButtonLink to="/register" size="lg">
                  {t('landing.join')}
                </ButtonLink>
              </div>
              <p className="mt-3 text-ink-2">{t('landing.joinNote')}</p>
            </>
          )}
        </div>
      </section>
    </>
  )
}
/** True when the element comes within one screen of view, or soon after the page has opened. */
function useNear() {
  const ref = useRef<HTMLDivElement>(null)
  const [near, setNear] = useState(() => typeof IntersectionObserver === 'undefined')
  useEffect(() => {
    if (near || !ref.current) return
    const seen = new IntersectionObserver(([e]) => e?.isIntersecting && setNear(true), { rootMargin: '100% 0px' })
    seen.observe(ref.current)
    // Or once the top of the page is finished: a keyboard or a screen reader does not scroll to find things.
    const idle = setTimeout(() => setNear(true), 1500)
    return () => {
      seen.disconnect()
      clearTimeout(idle)
    }
  }, [near])
  return { near, ref }
}

/** The five ways a scam reaches somebody, each with its own drawing. */
const CHANNELS = [
  ['sms', 'sms'],
  ['whatsapp', 'whatsapp'],
  ['call', 'call'],
  ['bank', 'transfer'],
  ['link', 'link'],
] as const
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
            <dd className="font-display whitespace-nowrap text-[clamp(0.98rem,0.6rem+1.35vw,1.75rem)] font-semibold tabular-nums">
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
  scene,
  children,
}: {
  scene: World
  title: string
  text: string
  to: string
  link: string
  note?: string
  children: ReactNode
}) {
  return (
    <section className="frame-pad flex flex-col py-16 max-lg:border-b max-lg:border-line max-lg:last:border-0">
      <Scene name={scene} className="mb-7 h-56 self-center" />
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
