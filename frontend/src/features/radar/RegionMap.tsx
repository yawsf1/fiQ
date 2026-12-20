import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { at, Box } from '@/design/Medina'
import { cx } from '@/design/cx'
import type { Radar } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { REGIONS } from '../check/kinds'

/** Cells follow the country's real neighbourhoods: coast to the left, Oriental to the right, Dakhla at the bottom. */
const CELL: Record<(typeof REGIONS)[number], [number, number]> = {
  TANGER_TETOUAN: [0, 0],
  FES_MEKNES: [1, 0],
  ORIENTAL: [2, 0],
  RABAT_SALE_KENITRA: [0, 1],
  BENI_MELLAL: [1, 1],
  DRAA_TAFILALET: [2, 1],
  CASABLANCA_SETTAT: [0, 2],
  MARRAKECH_SAFI: [1, 2],
  SOUSS_MASSA: [1, 3],
  GUELMIM: [1, 4],
  LAAYOUNE: [1, 5],
  DAKHLA: [1, 6],
}

/** Height shows how many reports; the list beside it carries the same numbers in words. */
export function RegionMap({ regions, className }: { regions: Radar['regions']; className?: string }) {
  const { t } = useTranslation()
  const f = useFormat()
  const [active, setActive] = useState<string | null>(null)
  const by = new Map(regions.map((r) => [r.region, r]))
  const max = Math.max(1, ...regions.map((r) => r.reports ?? 0))
  const cells = [...REGIONS].sort((a, b) => CELL[a][0] + CELL[a][1] - CELL[b][0] - CELL[b][1])
  const ranked = [...REGIONS].sort((a, b) => (by.get(b)?.reports ?? 0) - (by.get(a)?.reports ?? 0))
  return (
    <div className={cx('grid items-center gap-8 md:grid-cols-[1.1fr_1fr]', className)}>
      <svg viewBox="-212 -46 320 236" className="mx-auto w-full max-w-lg" role="img" aria-label={t('radar.mapLabel')}>
        {cells.map((r) => {
          const [x, y] = CELL[r]
          const n = by.get(r)?.reports ?? 0
          const h = n ? 8 + (n / max) * 26 : 3
          const [tx, ty] = at(x + 0.5, y + 0.5, h)
          return (
            <g
              key={r}
              onMouseEnter={() => setActive(r)}
              onMouseLeave={() => setActive(null)}
              className="transition-opacity"
              style={{ opacity: active && active !== r ? 0.45 : 1 }}
            >
              <Box x={x + 0.05} y={y + 0.05} w={0.9} d={0.9} h={h} tone={n ? 'blue' : 'sand'} />
              {n > 0 && (
                <text
                  x={tx}
                  y={ty + 4}
                  textAnchor="middle"
                  fontSize={11}
                  fontWeight={700}
                  style={{ fill: 'var(--ink)', fontFamily: 'var(--font-display)' }}
                >
                  {f.compact(n)}
                </text>
              )}
            </g>
          )
        })}
      </svg>
      <ol className="text-[0.95rem]">
        {ranked.map((r) => {
          const c = by.get(r)
          return (
            <li
              key={r}
              onMouseEnter={() => setActive(r)}
              onMouseLeave={() => setActive(null)}
              className={cx(
                'flex items-baseline justify-between gap-4 rounded-sm px-2.5 py-1.5 transition-colors',
                active === r && 'bg-accent-soft',
              )}
            >
              <span>{t(`region.${r}`)}</span>
              <span className="text-end tabular-nums">
                {c?.suppressed ? (
                  <span className="text-[0.86rem] text-ink-2">{t('radar.suppressed')}</span>
                ) : (
                  <strong className="font-semibold">{f.number(c?.reports ?? 0)}</strong>
                )}
              </span>
            </li>
          )
        })}
      </ol>
    </div>
  )
}
