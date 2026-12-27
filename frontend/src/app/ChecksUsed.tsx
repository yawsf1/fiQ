import { ScanSearch } from 'lucide-react'
import { Popover } from 'radix-ui'
import { useTranslation } from 'react-i18next'
import { cx } from '@/design/cx'
import { ButtonLink, Meter } from '@/design/ui'
import { useFormat } from '@/lib/format'
import { useCheckUsage } from '@/lib/usage'

/** How much of the allowance is gone, always in sight. Nothing is shown while unknown: a wrong number is worse than none. */
export function ChecksUsed() {
  const { t } = useTranslation()
  const f = useFormat()
  const { data } = useCheckUsage()
  if (!data) return null
  const { used, limit, nextAt, plan } = data
  const share = limit ? Math.min(1, used / limit) : 1
  const left = Math.max(0, limit - used)
  const tone = left === 0 ? 'danger' : share >= 0.75 ? 'warn' : 'accent'
  return (
    <Popover.Root>
      <Popover.Trigger
        aria-label={t('usage.aria', { used: f.number(used), limit: f.number(limit) })}
        className="me-1 flex min-h-9 items-center gap-2 rounded-md border border-line bg-bg px-2.5 text-[0.88rem] transition-colors hover:border-ink-2"
      >
        <ScanSearch className="size-4 shrink-0 text-ink-2 max-sm:hidden" aria-hidden />
        <span className="text-ink-2 max-md:hidden">{t('usage.label')}</span>
        <span className={cx('ltr-data whitespace-nowrap font-semibold tabular-nums', left === 0 && 'text-danger')}>
          {f.number(used)} / {f.number(limit)}
        </span>
        <span className="h-1.5 w-12 overflow-hidden rounded-sm bg-sunken max-sm:hidden" aria-hidden>
          <span
            className={cx('block h-full rounded-sm', { danger: 'bg-danger', warn: 'bg-warn', accent: 'bg-accent' }[tone])}
            style={{ width: `${share * 100}%` }}
          />
        </span>
      </Popover.Trigger>
      <Popover.Portal>
        <Popover.Content
          align="end"
          sideOffset={8}
          collisionPadding={12}
          aria-label={t('usage.title')}
          className="z-(--z-toast) w-72 rounded-lg border border-line bg-surface p-4 shadow-3 animate-[pop_.14s_var(--ease-out)]"
        >
          <p className="font-semibold">{t('usage.title')}</p>
          <p className="mb-3 mt-0.5 text-[0.9rem] text-ink-2">
            {left ? t('usage.left', { count: left, n: f.number(left) }) : t('usage.none')}
          </p>
          <Meter value={share} label={t('usage.title')} tone={tone} />
          <p className="mt-3 text-[0.86rem] text-ink-2">
            {t('usage.window')} {used > 0 && nextAt && t('usage.next', { time: f.dateTime(nextAt) })}
          </p>
          {plan === 'FREE' && (
            <ButtonLink to="/pricing?for=people" size="sm" className="mt-4 w-full">
              {t('usage.more')}
            </ButtonLink>
          )}
        </Popover.Content>
      </Popover.Portal>
    </Popover.Root>
  )
}
