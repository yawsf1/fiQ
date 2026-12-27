import { Check, EyeOff } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { cx } from '@/design/cx'
import { Scene } from '@/design/scenes'

const TITLE = 'text-[clamp(1.6rem,1.15rem+1.7vw,2.5rem)]'

/** The same payment seen twice: by one bank, and by one bank that asks fiQ. */
export function Compare({ className }: { className?: string }) {
  const { t } = useTranslation()
  return (
    <section className={className}>
      <div className="grid gap-x-14 gap-y-4 lg:grid-cols-2">
        <h2 className={TITLE}>{t('compare.title')}</h2>
        <p className="max-w-xl text-[1.05rem] text-ink-2">{t('compare.lead')}</p>
      </div>
      <div className="mt-9 grid gap-5 lg:grid-cols-2">
        {(['alone', 'with'] as const).map((side) => {
          const better = side === 'with'
          return (
            <div
              key={side}
              className={cx('flex flex-col rounded-lg border', better ? 'border-band bg-band text-on-band' : 'border-line bg-surface')}
            >
              <div className="flex items-end justify-between gap-4 px-6 pt-5">
                <h3 className="self-center text-[1.25rem]">{t(`compare.${side}`)}</h3>
                <Scene name={better ? 'network' : 'bank'} className="h-36 shrink-0" />
              </div>
              <ul className={cx('divide-y border-t', better ? 'divide-white/20 border-white/20' : 'divide-line border-line')}>
                {[1, 2, 3].map((n) => (
                  <li key={n} className="flex gap-3.5 px-6 py-4">
                    {better ? (
                      <Check className="mt-0.5 size-5 shrink-0 text-saffron" strokeWidth={3} aria-hidden />
                    ) : (
                      <EyeOff className="mt-0.5 size-5 shrink-0 text-ink-2" aria-hidden />
                    )}
                    <span>
                      <span className="block font-semibold">{t(`compare.when${n}`)}</span>
                      <span className={cx('block', !better && 'text-ink-2')}>{t(`compare.${side}${n}`)}</span>
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          )
        })}
      </div>
    </section>
  )
}

const TEAMS = [
  ['service', 'alerts'],
  ['fraud', 'gate'],
  ['developers', 'book'],
] as const
/** Who works with fiQ inside a bank, and what is on their screen. */
export function Teams({ className }: { className?: string }) {
  const { t } = useTranslation()
  return (
    <section className={className}>
      <h2 className={TITLE}>{t('teams.title')}</h2>
      <ul className="mt-9 grid gap-5 md:grid-cols-3">
        {TEAMS.map(([k, scene]) => (
          <li key={k} className="flex flex-col rounded-lg border border-line bg-surface">
            <div className="grid h-48 place-items-end justify-center border-b border-line bg-bg px-4 pt-4">
              <Scene name={scene} className="h-44" />
            </div>
            <div className="p-6">
              <h3 className="text-[1.15rem]">{t(`teams.${k}`)}</h3>
              <p className="mt-1.5 text-ink-2">{t(`teams.${k}Detail`)}</p>
            </div>
          </li>
        ))}
      </ul>
    </section>
  )
}
