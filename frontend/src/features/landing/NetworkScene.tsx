import { BellRing, CircleCheck, Clock, Landmark, PhoneCall, TriangleAlert } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { cx } from '@/design/cx'
import { Rooster, type Mood } from '@/design/Rooster'
import { useFormat } from '@/lib/format'

export type BankState = 'idle' | 'paid' | 'warned' | 'held' | 'alerted'
export interface SceneBank {
  name: string
  amount?: number
  state: BankState
}
const LOOK = {
  idle: { icon: Clock, tone: 'text-ink-2', box: 'border-line bg-surface' },
  paid: { icon: CircleCheck, tone: 'text-safe', box: 'border-line bg-surface' },
  warned: { icon: TriangleAlert, tone: 'text-warn', box: 'border-warn bg-warn-soft' },
  held: { icon: TriangleAlert, tone: 'text-danger', box: 'border-danger bg-danger-soft' },
  alerted: { icon: PhoneCall, tone: 'text-danger', box: 'border-danger bg-danger-soft' },
} as const

/** Four banks, one account. Each bank sees its own payment; the rooster in the middle sees them all. */
export function NetworkScene({ banks, mood, caption, account }: { banks: SceneBank[]; mood: Mood; caption: string; account: string }) {
  const { t } = useTranslation()
  const f = useFormat()
  return (
    <div>
      <ul className="grid grid-cols-2 gap-3 sm:grid-cols-4">
        {banks.map((b) => {
          const look = LOOK[b.state]
          return (
            <li key={b.name} className={cx('min-w-0 rounded-md border p-3 transition-colors duration-500', look.box)}>
              <p className="flex items-center gap-2 text-[0.88rem] font-semibold">
                <Landmark className="size-4 shrink-0 text-accent" aria-hidden />
                <bdi className="min-w-0 leading-snug sm:truncate">{b.name}</bdi>
              </p>
              <p className="mt-2 font-display whitespace-nowrap text-[1.02rem] font-semibold tabular-nums sm:text-[1.15rem]">
                {b.amount ? f.mad(b.amount) : '—'}
              </p>
              <p className={cx('mt-1 flex items-start gap-1.5 text-[0.82rem] font-medium leading-snug', look.tone)}>
                <look.icon className="mt-px size-4 shrink-0" aria-hidden />
                {t(`scene.${b.state}`)}
              </p>
            </li>
          )
        })}
      </ul>
      {/* The wire lights up from the top of every bank that paid. */}
      <svg viewBox="0 0 400 84" preserveAspectRatio="none" className="block h-16 w-full max-sm:hidden" aria-hidden="true">
        {banks.map((b, i) => {
          const x = 50 + i * 100
          const d = `M${x} 0 C${x} 52 200 30 200 84`
          const on = b.state !== 'idle'
          return (
            <g key={b.name} fill="none">
              <path d={d} stroke="var(--line)" strokeWidth={1.5} vectorEffect="non-scaling-stroke" />
              <path
                d={d}
                stroke={b.state === 'paid' ? 'var(--accent)' : b.state === 'warned' ? 'var(--saffron)' : 'var(--danger)'}
                strokeWidth={2.5}
                vectorEffect="non-scaling-stroke"
                style={{
                  clipPath: `inset(-4px -4px ${on ? '-4px' : '100%'} -4px)`,
                  transition: 'clip-path .8s var(--ease-out), stroke .4s',
                }}
              />
            </g>
          )
        })}
      </svg>
      <div className="flex flex-wrap items-center gap-x-5 gap-y-3 rounded-md border border-line bg-surface p-4 max-sm:mt-3 sm:flex-nowrap">
        <Rooster mood={mood} className="w-20 shrink-0 sm:w-24" />
        <div className="min-w-0 flex-1 basis-52">
          <p className="min-h-[3em] text-[1.02rem] font-medium leading-snug" role="status">
            {caption}
          </p>
          <p className="mt-1.5 flex flex-wrap items-center gap-x-2 text-[0.86rem] text-ink-2">
            <BellRing className="size-4 shrink-0" aria-hidden />
            {t('scene.account')} <bdi className="ltr-data font-medium text-ink">{account}</bdi>
          </p>
        </div>
      </div>
    </div>
  )
}
