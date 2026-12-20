import {
  Ban,
  HandCoins,
  Landmark,
  Link2Off,
  LockKeyhole,
  PhoneCall,
  ShieldQuestion,
  Sprout,
  Square,
  Volume2,
  type LucideIcon,
} from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { cx } from '@/design/cx'
import { Rooster, type Mood } from '@/design/Rooster'
import { Badge, Button, Meter, TextLink } from '@/design/ui'
import type { Analysis, Risk } from '@/lib/api'
import { useSpeech } from '@/lib/device'
import { useFormat } from '@/lib/format'

const LOOK: Record<Risk, { tone: 'safe' | 'neutral' | 'warn' | 'danger'; mood: Mood; panel: string }> = {
  LOW: { tone: 'safe', mood: 'asleep', panel: 'border-safe/40 bg-safe-soft' },
  UNKNOWN: { tone: 'neutral', mood: 'calm', panel: 'border-line bg-muted-soft' },
  ELEVATED: { tone: 'warn', mood: 'calm', panel: 'border-warn/40 bg-warn-soft' },
  HIGH: { tone: 'danger', mood: 'crow', panel: 'border-danger/40 bg-danger-soft' },
  CONFIRMED_CAMPAIGN: { tone: 'danger', mood: 'crow', panel: 'border-danger/40 bg-danger-soft' },
}
export const RISKY: Risk[] = ['ELEVATED', 'HIGH', 'CONFIRMED_CAMPAIGN']
export function RiskBadge({ risk }: { risk: Risk }) {
  const { t } = useTranslation()
  return <Badge tone={LOOK[risk].tone}>{t(`risk.${risk}.badge`)}</Badge>
}
const ACTION_ICONS: Record<string, LucideIcon> = {
  NEVER_SHARE_CODE: LockKeyhole,
  DO_NOT_OPEN_LINK: Link2Off,
  CALL_OLD_NUMBER: PhoneCall,
  DO_NOT_PAY: HandCoins,
  USE_OFFICIAL_CHANNEL: Landmark,
  BLOCK_SENDER: Ban,
  VERIFY_SENDER: ShieldQuestion,
  STAY_CAUTIOUS: Sprout,
}

/** The library's own name for a scam is a word to translate, not a value to print. */
const reasonParams = (params: unknown, t: (key: string) => string) => {
  const p = params as Record<string, unknown>
  return typeof p.family === 'string' ? { ...p, family: t(`scam.${p.family}`) } : p
}

/** The name fiQ gives to what it recognised, precise when it is sure which scam it is. */
export function useScamName() {
  const { t } = useTranslation()
  return (a: Analysis) => {
    const scam = a.scam ?? a.signals.map((s) => (s.params as { family?: string }).family).find(Boolean)
    if (scam) return t(`scam.${scam}`)
    return a.category === 'NONE' || a.category === 'OTHER' ? undefined : t(`category.${a.category}`)
  }
}

/** Order matters for someone under pressure: the answer, what to do, then why. */
export function Verdict({ analysis: a, compact }: { analysis: Analysis; compact?: boolean }) {
  const { t, i18n } = useTranslation()
  const speech = useSpeech(i18n.language)
  const look = LOOK[a.risk]
  const category = a.category !== 'NONE' ? t(`category.${a.category}`) : null
  const reasons = a.signals.filter((s) => s.weight !== 0).slice(0, compact ? 3 : 8)
  return (
    <div className="rise">
      <div className={cx('flex items-center gap-4 rounded-lg border px-5 py-4 sm:gap-6 sm:px-6', look.panel)}>
        <div className="min-w-0 flex-1" role="status">
          <p className={cx('font-display font-bold leading-tight', compact ? 'text-[1.25rem]' : 'text-[1.4rem] sm:text-[1.75rem]')}>
            {t(`risk.${a.risk}.title`)}
          </p>
          <p className="mt-1.5">{t(`risk.${a.risk}.detail`)}</p>
          <div className="mt-3 flex flex-wrap items-center gap-2 empty:hidden">
            {category && <Badge className="bg-surface">{category}</Badge>}
            {a.scam && <Badge className="bg-surface">{t(`scam.${a.scam}`)}</Badge>}
            {speech && (
              <Button
                size="sm"
                variant="quiet"
                aria-pressed={speech.speaking}
                onClick={() =>
                  speech.toggle(
                    [`risk.${a.risk}.title`, `risk.${a.risk}.detail`, ...a.actions.map((c) => `action.${c}.title`)]
                      .map((k) => t(k))
                      .join('. '),
                  )
                }
              >
                {speech.speaking ? <Square className="size-4" aria-hidden /> : <Volume2 className="size-4" aria-hidden />}
                {t(speech.speaking ? 'speak.stop' : 'speak.start')}
              </Button>
            )}
          </div>
        </div>
        <Rooster mood={look.mood} className={cx('shrink-0', compact ? 'w-20 max-sm:hidden' : 'w-20 sm:w-28')} />
      </div>

      <div className={cx('mt-5 grid gap-5', !compact && 'lg:grid-cols-2')}>
        <section className={cx(!compact && 'min-w-0 rounded-lg border border-line bg-surface p-5')}>
          <h2 className="text-[1.02rem]">{t('result.todo')}</h2>
          <ul className="mt-3 grid gap-y-3.5">
            {a.actions.map((code) => {
              const Icon = ACTION_ICONS[code] ?? Sprout
              return (
                <li key={code} className="flex gap-3">
                  <Icon className="mt-0.5 size-5 shrink-0 text-accent" strokeWidth={2} aria-hidden />
                  <span>
                    <span className="block font-semibold leading-snug">{t(`action.${code}.title`)}</span>
                    {!compact && <span className="block text-[0.94rem] text-ink-2">{t(`action.${code}.detail`)}</span>}
                  </span>
                </li>
              )
            })}
          </ul>
        </section>

        {(reasons.length > 0 || a.explanation) && (
          <section className={cx(!compact && 'min-w-0 rounded-lg border border-line bg-surface p-5')}>
            <h2 className="text-[1.02rem]">{t('result.why')}</h2>
            {a.explanation && (
              <p className="mt-2" dir="auto">
                {a.explanation}
              </p>
            )}
            <ul className="mt-2 divide-y divide-line">
              {reasons.map((s, i) => (
                <li key={s.code + i} className="py-2.5 leading-snug">
                  <span>{t(`signal.${s.code}`, reasonParams(s.params, t))}</span>{' '}
                  {s.excerpt && !compact && (
                    <span className="inline-block max-w-full rounded-sm bg-saffron-soft px-1.5 py-0.5 align-middle text-[0.9rem] [overflow-wrap:anywhere]">
                      <bdi dir="auto">{s.excerpt}</bdi>
                    </span>
                  )}
                </li>
              ))}
            </ul>
          </section>
        )}
      </div>
    </div>
  )
}

/** The three sources stay apart: one blended percentage would hide where the answer comes from. */
export function Sources({ analysis: a }: { analysis: Analysis }) {
  const { t } = useTranslation()
  const f = useFormat()
  const rows = [
    { key: 'evidence', value: a.score, text: f.percent(a.score) },
    {
      key: 'community',
      value: a.indicatorReputation,
      text: a.indicatorReputation > 0 ? f.percent(a.indicatorReputation) : t('result.source.nothing'),
    },
    { key: 'model', value: a.modelConfidence, text: a.modelConfidence === null ? t('result.source.off') : f.percent(a.modelConfidence) },
  ]
  return (
    <details className="group">
      <summary className="flex min-h-11 w-fit items-center font-semibold">
        <span className="link">{t('result.source.title')}</span>
      </summary>
      <dl className="mt-2 max-w-xl space-y-4">
        {rows.map((r) => (
          <div key={r.key}>
            <div className="mb-1 flex items-baseline justify-between gap-4">
              <dt className="font-medium">{t(`result.source.${r.key}`)}</dt>
              <dd className="tabular-nums text-ink-2">{r.text}</dd>
            </div>
            <Meter value={r.value ?? 0} label={t(`result.source.${r.key}`)} />
          </div>
        ))}
      </dl>
      <p className="mt-4 text-[0.92rem] text-ink-2">
        {t('result.source.note')} <TextLink to="/how-it-works">{t('result.source.more')}</TextLink>
      </p>
    </details>
  )
}
