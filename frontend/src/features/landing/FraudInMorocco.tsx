import { ArrowUpRight, RotateCcw } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { cx } from '@/design/cx'
import { Rooster } from '@/design/Rooster'
import { Button } from '@/design/ui'
import { useFormat } from '@/lib/format'

const SOURCES = {
  telquel: ['TelQuel', 'https://telquel.ma/2026/08/21/how-scammers-are-emptying-moroccans-bank-accounts_2001139'],
  speed: ['Le Matin', 'https://lematin.ma/societe/escroqueries-en-ligne-au-maroc-49-des-victimes-piegees-en-30-min/351006'],
  loss: ['Kaspersky', 'https://www.kaspersky.com/blog/the-great-messaging-heist/55820/'],
  whatsapp: ['Le Matin', 'https://lematin.ma/societe/reseaux-sociaux-le-maroc-compte-pres-de-23-millions-dutilisateurs/375101/amp'],
  sms: [
    'Le360',
    'https://fr.le360.ma/economie/la-5g-sinstalle-au-maroc-et-attire-deja-plus-de-26-millions-dutilisateurs_F773V624FRFB5NV6OOGRKQL5FQ/',
  ],
  committee: [
    'Le360',
    'https://fr.le360.ma/economie/criminalite-financiere-le-maroc-muscle-sa-riposte-face-a-des-cyber-escroqueries-dopees-par-lia_DZQYGMZOLFB4TJ4HLJM5QL4KVU/',
  ],
  dgssi: [
    'Le360',
    'https://fr.le360.ma/societe/fausses-amendes-routieres-la-dgssi-alerte-sur-une-campagne-de-sms-frauduleux_2SYO73L7PRCI3ADTVG333SUQQI/',
  ],
} as const

function Source({ of }: { of: keyof typeof SOURCES }) {
  const { t } = useTranslation()
  const [name, href] = SOURCES[of]
  return (
    <a href={href} target="_blank" rel="noreferrer" className="link inline-flex items-center gap-1 text-[0.86rem]">
      <span className="sr-only">{t('morocco.source')} </span>
      <bdi>{name}</bdi>
      <ArrowUpRight className="size-3.5 rtl:-scale-x-100" aria-hidden />
    </a>
  )
}

const SCAMS = 100
const QUICK = 49 // of a hundred: 49.3% in the study
const MINUTES = 30
const RUN = 5200
const COLUMNS = 20
/** A fixed shuffle: the same squares turn red on every visit, scattered over the whole panel. */
const RANK = Array.from({ length: SCAMS }, (_, i) => (i * 37 + 11) % SCAMS)

/** The real figures, then the conclusion they force: half of the scams are over before anyone can react alone. */
export function FraudInMorocco() {
  const { t } = useTranslation()
  const f = useFormat()
  const [minute, setMinute] = useState(0)
  const [warned, setWarned] = useState(false)
  const [run, setRun] = useState(0)
  const root = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (matchMedia('(prefers-reduced-motion: reduce)').matches || typeof IntersectionObserver === 'undefined') {
      setMinute(MINUTES)
      return setWarned(true)
    }
    const seen = new IntersectionObserver(
      ([e]) => {
        if (!e?.isIntersecting) return
        seen.disconnect()
        setRun(1)
      },
      { threshold: 0.4 },
    )
    if (root.current) seen.observe(root.current)
    return () => seen.disconnect()
  }, [])
  useEffect(() => {
    if (!run) return
    let frame = 0
    let timer: ReturnType<typeof setTimeout>
    const start = performance.now()
    const tick = (now: number) => {
      const at = Math.min(1, (now - start) / RUN)
      setMinute(Math.floor(at * MINUTES))
      if (at < 1) frame = requestAnimationFrame(tick)
      else timer = setTimeout(() => setWarned(true), 1600)
    }
    frame = requestAnimationFrame(tick)
    return () => {
      cancelAnimationFrame(frame)
      clearTimeout(timer)
    }
  }, [run])
  const over = Math.round((minute / MINUTES) * QUICK)

  const figures = [
    ['complaints', f.number(982), 'telquel'],
    ['lost', t('morocco.million', { n: f.number(21.3) }), 'telquel'],
    ['average', `≈ ${f.mad(5000)}`, 'loss'],
    ['whatsapp', f.share(0.967), 'whatsapp'],
  ] as const
  return (
    <section className="border-b border-line" aria-labelledby="morocco">
      <div className="frame-pad grid gap-x-14 gap-y-4 pb-10 pt-16 sm:pt-20 lg:grid-cols-2">
        <h2 id="morocco" className="text-[clamp(1.6rem,1.15rem+1.7vw,2.5rem)]">
          {t('morocco.title')}
        </h2>
        <p className="max-w-xl text-[1.05rem] text-ink-2">{t('morocco.lead')}</p>
      </div>

      <dl className="grid gap-px border-y border-line bg-line sm:grid-cols-2 lg:grid-cols-4">
        {figures.map(([key, value, source]) => (
          <div key={key} className="flex flex-col bg-surface px-(--frame-pad) py-7">
            <dt className="order-2 mt-2 text-[0.94rem] leading-snug text-ink-2">{t(`morocco.${key}`)}</dt>
            <dd className="order-1 font-display whitespace-nowrap text-[clamp(1.5rem,1.1rem+.75vw,1.85rem)] font-semibold leading-tight tabular-nums">
              {value}
            </dd>
            <dd className="order-3 mt-auto pt-3">
              <Source of={source} />
            </dd>
          </div>
        ))}
      </dl>

      <div ref={root} className="iso-grid frame-pad grid items-center gap-x-14 gap-y-8 py-14 sm:py-16 lg:grid-cols-[1.15fr_1fr]">
        <div>
          <div className="mb-3 flex items-end justify-between gap-4">
            <p className="font-display text-[2rem] font-semibold leading-none tabular-nums" dir="ltr" aria-hidden="true">
              {String(minute).padStart(2, '0')}:00
            </p>
            <p className="text-end text-[0.88rem] text-ink-2">{t('morocco.hundred')}</p>
          </div>
          <div className="mb-4 h-1.5 overflow-hidden rounded-sm bg-sunken" aria-hidden="true">
            <div
              className="h-full origin-left bg-danger rtl:origin-right"
              style={{ transform: `scaleX(${minute / MINUTES})`, transition: 'transform .18s linear' }}
            />
          </div>
          <div
            role="img"
            aria-label={t('morocco.picture')}
            className="grid gap-1 sm:gap-1.5"
            style={{ gridTemplateColumns: `repeat(${COLUMNS}, minmax(0, 1fr))` }}
          >
            {RANK.map((rank, i) => {
              const state = rank < over ? 'over' : warned ? 'warned' : 'open'
              const distance = Math.abs((i % COLUMNS) - COLUMNS / 2) + Math.floor(i / COLUMNS)
              return (
                <span
                  key={i}
                  className={cx(
                    'aspect-square rounded-[3px] border transition-colors duration-500',
                    state === 'over'
                      ? 'border-danger bg-danger'
                      : state === 'warned'
                        ? 'border-accent bg-accent'
                        : 'border-line bg-surface',
                  )}
                  style={{ transitionDelay: state === 'warned' ? `${distance * 60}ms` : undefined }}
                />
              )
            })}
          </div>
          <ul className="mt-4 flex flex-wrap gap-x-6 gap-y-2 text-[0.88rem] text-ink-2">
            <li className="flex items-center gap-2">
              <span className="size-3 rounded-[3px] bg-danger" aria-hidden /> {t('morocco.over')}
            </li>
            <li className="flex items-center gap-2">
              <span className="size-3 rounded-[3px] bg-accent" aria-hidden /> {t('morocco.warned')}
            </li>
          </ul>
        </div>
        <div>
          <div className="flex items-start gap-5">
            <Rooster mood={warned ? 'crow' : minute > 0 ? 'calm' : 'asleep'} className="w-20 shrink-0 sm:w-24" />
            <div>
              <h3 className="text-[clamp(1.3rem,1.1rem+.9vw,1.75rem)] leading-tight">{t('morocco.half')}</h3>
              <p className="mt-1.5">
                <Source of="speed" />
              </p>
            </div>
          </div>
          <p className="mt-5 text-[1.05rem] text-ink-2">{t('morocco.soWhat')}</p>
          <p className={cx('hand mt-3 text-[1.25rem] transition-opacity duration-700 motion-reduce:opacity-100', !warned && 'opacity-0')}>
            {t('morocco.next')}
          </p>
          <div className="mt-3 min-h-10">
            {warned && run > 0 && (
              <Button
                size="sm"
                variant="quiet"
                onClick={() => {
                  setWarned(false)
                  setMinute(0)
                  setRun((r) => r + 1)
                }}
              >
                <RotateCcw className="size-4" aria-hidden /> {t('story.again')}
              </Button>
            )}
          </div>
        </div>
      </div>

      <ul className="grid gap-px border-t border-line bg-line lg:grid-cols-3">
        {(['sms', 'dgssi', 'committee'] as const).map((k) => (
          <li key={k} className="bg-surface px-(--frame-pad) py-6">
            <h3 className="text-[1.05rem] leading-snug">{t(`morocco.${k}`)}</h3>
            <p className="mt-1.5 text-[0.95rem] text-ink-2">{t(`morocco.${k}Detail`)}</p>
            <p className="mt-2">
              <Source of={k} />
            </p>
          </li>
        ))}
      </ul>
    </section>
  )
}
