import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useFormat } from '@/lib/format'
import { cx } from './cx'

export interface Bar {
  day: string
  value: number
  /** Part of `value` drawn in the second colour. */
  part?: number
}

/** Counts over time. One scale, hover or arrow keys to read a day, and the same numbers as a table. */
export function BarChart({
  data,
  label,
  unit,
  partLabel,
  height = 190,
  bucket = 'DAY',
}: {
  data: Bar[]
  label: string
  unit: (n: number) => string
  partLabel?: string
  height?: number
  /** What one bar stands for. */
  bucket?: 'DAY' | 'WEEK' | 'MONTH'
}) {
  const { t } = useTranslation()
  const f = useFormat()
  const name = (d: string) => (bucket === 'MONTH' ? f.month(d) : bucket === 'WEEK' ? t('chart.week', { day: f.dayYear(d) }) : f.day(d))
  const [at, setAt] = useState<number | null>(null)
  const max = Math.max(1, ...data.map((d) => d.value))
  const total = data.reduce((s, d) => s + d.value, 0)
  const shown = at === null ? null : data[at]
  return (
    <figure>
      <figcaption className="mb-3 flex flex-wrap items-baseline justify-between gap-x-4">
        <span className="font-semibold">{label}</span>
        <span className="text-[0.92rem] tabular-nums text-ink-2" aria-live="polite">
          {shown
            ? `${name(shown.day)} · ${unit(shown.value)}${shown.part !== undefined ? ` · ${f.number(shown.part)} ${partLabel}` : ''}`
            : unit(total)}
        </span>
      </figcaption>
      <div
        tabIndex={0}
        role="img"
        aria-label={`${label}: ${unit(total)}`}
        onMouseLeave={() => setAt(null)}
        onBlur={() => setAt(null)}
        onKeyDown={(e) => {
          const step = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0
          if (!step) return
          e.preventDefault()
          const d = document.documentElement.dir === 'rtl' ? -step : step
          setAt((i) => Math.min(data.length - 1, Math.max(0, (i ?? (d > 0 ? -1 : data.length)) + d)))
        }}
        className="relative mt-8 flex items-end gap-px sm:gap-[2px] rounded-sm border-b border-line"
        style={{ height }}
      >
        <span className="pointer-events-none absolute inset-x-0 top-0 border-t border-dashed border-chart-grid text-[0.76rem] tabular-nums text-ink-2">
          <span className="absolute -top-[1.45rem] start-0">{f.number(max)}</span>
        </span>
        {data.map((d, i) => (
          <div key={d.day} className="relative flex h-full flex-1 flex-col justify-end" onMouseEnter={() => setAt(i)}>
            <div
              className={cx(
                'mx-auto flex w-full max-w-6 flex-col justify-end overflow-hidden rounded-t-sm transition-opacity',
                at !== null && at !== i && 'opacity-45',
              )}
              style={{ height: `${(d.value / max) * 100}%`, minHeight: d.value ? 3 : 0 }}
            >
              {d.part ? <div className="mb-[2px] bg-chart-2" style={{ height: `${(d.part / d.value) * 100}%` }} /> : null}
              <div className="flex-1 bg-chart" />
            </div>
          </div>
        ))}
      </div>
      <div className="mt-1.5 flex justify-between text-[0.8rem] text-ink-2">
        <span>{data[0] && name(data[0].day)}</span>
        <span>{data.length > 0 && name(data[data.length - 1]!.day)}</span>
      </div>
      {partLabel && (
        <div className="mt-2 flex gap-5 text-[0.86rem]">
          <span className="flex items-center gap-2">
            <i className="size-3 rounded-sm bg-chart" /> {t('chart.other')}
          </span>
          <span className="flex items-center gap-2">
            <i className="size-3 rounded-sm bg-chart-2" /> {partLabel}
          </span>
        </div>
      )}
      <details className="mt-2 text-[0.88rem]">
        <summary className="w-fit text-ink-2">
          <span className="link">{t('chart.table')}</span>
        </summary>
        <div className="mt-2 max-h-56 overflow-y-auto">
          <table className="w-full">
            <tbody>
              {data.map((d) => (
                <tr key={d.day} className="border-b border-line">
                  <th scope="row" className="py-1 text-start font-normal">
                    {name(d.day)}
                  </th>
                  <td className="py-1 text-end tabular-nums">{f.number(d.value)}</td>
                  {partLabel && <td className="py-1 text-end tabular-nums">{f.number(d.part ?? 0)}</td>}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
    </figure>
  )
}
