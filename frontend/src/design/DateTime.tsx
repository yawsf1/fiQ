import { CalendarDays, ChevronLeft, ChevronRight } from 'lucide-react'
import { Popover } from 'radix-ui'
import { useState } from 'react'
import { isArabic } from '@/lib/i18n'
import { useTranslation } from 'react-i18next'
import { useFormat } from '@/lib/format'
import { cx } from './cx'
import { Button } from './ui'

const pad = (n: number) => String(n).padStart(2, '0')

/** Past dates only: every use in fiQ records something that already happened. Weeks start on Monday. */
export function DateTimeField({ value, onChange, id }: { value: string | null; onChange: (iso: string | null) => void; id?: string }) {
  const { t, i18n } = useTranslation()
  const f = useFormat()
  const [open, setOpen] = useState(false)
  const selected = value ? new Date(value) : null
  const [view, setView] = useState(() => selected ?? new Date())
  const [time, setTime] = useState(selected ? `${pad(selected.getHours())}:${pad(selected.getMinutes())}` : '12:00')
  const l = isArabic(i18n.language) ? 'ar-MA-u-nu-latn' : i18n.language
  const first = new Date(view.getFullYear(), view.getMonth(), 1)
  const lead = (first.getDay() + 6) % 7
  const days = new Date(view.getFullYear(), view.getMonth() + 1, 0).getDate()
  const now = new Date()
  const pick = (day: number, at = time) => {
    const [h = 12, m = 0] = at.split(':').map(Number)
    const d = new Date(view.getFullYear(), view.getMonth(), day, h, m)
    onChange((d > now ? now : d).toISOString())
  }
  const month = (delta: number) => setView(new Date(view.getFullYear(), view.getMonth() + delta, 1))
  const step = 'grid size-10 place-items-center rounded-sm hover:bg-muted-soft disabled:opacity-40'
  return (
    <Popover.Root open={open} onOpenChange={setOpen}>
      <Popover.Trigger id={id} className="field flex min-h-11 items-center justify-between gap-3 text-start">
        <span className={value ? '' : 'text-ink-2'}>{value ? f.dateTime(value) : t('date.choose')}</span>
        <CalendarDays className="size-5 text-ink-2" aria-hidden />
      </Popover.Trigger>
      <Popover.Portal>
        <Popover.Content
          sideOffset={6}
          align="start"
          collisionPadding={12}
          className="z-(--z-toast) w-80 max-w-[calc(100vw-1.5rem)] rounded-md border border-line bg-surface p-4 shadow-3 animate-[pop_.14s_var(--ease-out)]"
        >
          <div className="mb-2 flex items-center justify-between">
            <button type="button" className={step} aria-label={t('date.previousMonth')} onClick={() => month(-1)}>
              <ChevronLeft className="size-5 rtl:-scale-x-100" />
            </button>
            <span className="font-semibold">{new Intl.DateTimeFormat(l, { month: 'long', year: 'numeric' }).format(first)}</span>
            <button
              type="button"
              className={step}
              aria-label={t('date.nextMonth')}
              disabled={view.getFullYear() === now.getFullYear() && view.getMonth() === now.getMonth()}
              onClick={() => month(1)}
            >
              <ChevronRight className="size-5 rtl:-scale-x-100" />
            </button>
          </div>
          <div className="grid grid-cols-7 text-center text-[0.9rem]">
            {Array.from({ length: 7 }, (_, i) => (
              <span key={i} className="py-1 text-[0.76rem] text-ink-2">
                {new Intl.DateTimeFormat(l, { weekday: 'narrow' }).format(new Date(2024, 0, i + 1))}
              </span>
            ))}
            {Array.from({ length: lead }, (_, i) => (
              <span key={`x${i}`} />
            ))}
            {Array.from({ length: days }, (_, i) => {
              const d = new Date(view.getFullYear(), view.getMonth(), i + 1)
              const on = selected?.toDateString() === d.toDateString()
              return (
                <button
                  key={i}
                  type="button"
                  disabled={d > now}
                  aria-pressed={on}
                  onClick={() => pick(i + 1)}
                  className={cx(
                    'grid h-10 place-items-center rounded-sm tabular-nums disabled:opacity-35',
                    on ? 'bg-accent font-semibold text-on-accent' : 'hover:bg-accent-soft disabled:hover:bg-transparent',
                  )}
                >
                  {i + 1}
                </button>
              )
            })}
          </div>
          <div className="mt-3 flex items-center gap-3 border-t border-line pt-3">
            <label className="flex items-center gap-2 text-[0.92rem]">
              {t('date.time')}
              <input
                className="field ltr-data w-24 px-2 py-1.5 text-center tabular-nums"
                inputMode="numeric"
                maxLength={5}
                value={time}
                onChange={(e) => {
                  const v = e.target.value
                  setTime(v)
                  if (selected && /^([01]?\d|2[0-3]):[0-5]\d$/.test(v)) pick(selected.getDate(), v)
                }}
              />
            </label>
            <Button size="sm" className="ms-auto" onClick={() => setOpen(false)}>
              {t('common.done')}
            </Button>
          </div>
        </Popover.Content>
      </Popover.Portal>
    </Popover.Root>
  )
}
