import { useMemo, type ReactNode } from 'react'

/** True isometric projection: one grid cell is CELL pixels along each ground axis, height goes straight up. */
const CELL = 40
const X = 0.866 * CELL
const Y = 0.5 * CELL
export const at = (x: number, y: number, z = 0): [number, number] => [(x - y) * X, (x + y) * Y - z]
export const pts = (...p: [number, number][]) => p.map(([a, b]) => `${a.toFixed(1)},${b.toFixed(1)}`).join(' ')

type Kind = 'house' | 'minaret' | 'riad' | 'souk' | 'palm' | 'gate'
export type Tone = 'clay' | 'blue' | 'mint' | 'sand' | 'sky' | 'rose'
export interface Building {
  kind: Kind
  x: number
  y: number
  tone: Tone
  h?: number
}

const face = (tone: string, side: 'top' | 'left' | 'right') =>
  side === 'top'
    ? `color-mix(in oklab, var(--h-${tone}), var(--iso-light) 34%)`
    : side === 'left'
      ? `var(--h-${tone})`
      : `color-mix(in oklab, var(--h-${tone}), var(--iso-shade) 26%)`

interface BoxProps {
  x: number
  y: number
  w: number
  d: number
  h: number
  z?: number
  tone: string
}
export function Box({ x, y, w, d, h, z = 0, tone }: BoxProps) {
  const top = z + h
  return (
    <>
      <polygon
        points={pts(at(x, y + d, z), at(x + w, y + d, z), at(x + w, y + d, top), at(x, y + d, top))}
        style={{ fill: face(tone, 'left') }}
      />
      <polygon
        points={pts(at(x + w, y + d, z), at(x + w, y, z), at(x + w, y, top), at(x + w, y + d, top))}
        style={{ fill: face(tone, 'right') }}
      />
      <polygon
        points={pts(at(x, y, top), at(x + w, y, top), at(x + w, y + d, top), at(x, y + d, top))}
        style={{ fill: face(tone, 'top') }}
      />
    </>
  )
}

/** Coordinate system painted onto a wall: u runs along its base, v goes up. */
function Wall({ x, y, side, children }: { x: number; y: number; side: 'left' | 'right'; children: ReactNode }) {
  const [e, f] = at(x, y)
  return <g transform={`matrix(0.866,${side === 'left' ? 0.5 : -0.5},0,1,${e},${f})`}>{children}</g>
}
/** A horseshoe-topped opening. */
const arch = (u: number, v: number, w: number, h: number) => `M${u} ${-v}v${-(h - w / 2)}a${w / 2} ${w / 2} 0 0 1 ${w} 0v${h - w / 2}z`

function Parapet({ x, y, w, d, h, tone }: BoxProps) {
  const i = 0.1
  return (
    <polygon
      points={pts(at(x + i, y + i, h - 4), at(x + w - i, y + i, h - 4), at(x + w - i, y + d - i, h - 4), at(x + i, y + d - i, h - 4))}
      style={{ fill: `color-mix(in oklab, var(--h-${tone}), var(--iso-shade) 12%)` }}
    />
  )
}

function House({ x, y, h = 44, tone }: Building) {
  const p = 0.1
  const [w, d] = [1 - 2 * p, 1 - 2 * p]
  const rows = h > 56 ? [h - 22, h - 42] : [h - 22]
  return (
    <>
      <Box x={x + p} y={y + p} w={w} d={d} h={h} tone={tone} />
      <Parapet x={x + p} y={y + p} w={w} d={d} h={h} tone={tone} />
      <Wall x={x + p} y={y + p + d} side="left">
        {rows.map((v) => (
          <g key={v}>
            <path className="win" d={arch(5, v, 6, 11)} />
            <path className="win" d={arch(20, v, 6, 11)} />
          </g>
        ))}
        {h > 34 && <path d={arch(12, 0, 8, 14)} style={{ fill: `color-mix(in oklab, var(--h-${tone}), var(--iso-shade) 55%)` }} />}
      </Wall>
      <Wall x={x + p + w} y={y + p + d} side="right">
        {rows.map((v) => (
          <g key={v}>
            <path className="win" d={arch(5, v, 6, 11)} />
            <path className="win" d={arch(20, v, 6, 11)} />
          </g>
        ))}
      </Wall>
    </>
  )
}

function Minaret({ x, y, h = 104, tone }: Building) {
  const p = 0.27
  const s = 0.46
  return (
    <>
      <Box x={x + p} y={y + p} w={s} d={s} h={h} tone={tone} />
      <Parapet x={x + p} y={y + p} w={s} d={s} h={h} tone={tone} />
      <Box x={x + 0.39} y={y + 0.39} w={0.22} d={0.22} h={17} z={h - 3} tone={tone} />
      {[0, 6, 11].map((z, i) => {
        const [cx, cy] = at(x + 0.5, y + 0.5, h + 18 + z)
        return <circle key={z} cx={cx} cy={cy} r={3.6 - i} style={{ fill: 'var(--saffron)' }} />
      })}
      <Wall x={x + p} y={y + p + s} side="left">
        <path className="win" d={arch(5.5, h - 26, 7, 15)} />
        <path className="win" d={arch(6.5, h - 54, 5, 11)} />
        <rect x={2} y={-(h - 7)} width={14.4} height={3} style={{ fill: 'var(--h-mint)' }} />
      </Wall>
      <Wall x={x + p + s} y={y + p + s} side="right">
        <path className="win" d={arch(5.5, h - 26, 7, 15)} />
        <path className="win" d={arch(6.5, h - 54, 5, 11)} />
        <rect x={2} y={-(h - 7)} width={14.4} height={3} style={{ fill: 'color-mix(in oklab, var(--h-mint), var(--iso-shade) 26%)' }} />
      </Wall>
    </>
  )
}

function Riad(b: Building) {
  const { x, y, h = 34, tone } = b
  const q = 0.28
  return (
    <>
      <Box x={x + 0.06} y={y + 0.06} w={0.88} d={0.88} h={h} tone={tone} />
      <polygon
        points={pts(at(x + q, y + q, h), at(x + 1 - q, y + q, h), at(x + 1 - q, y + 1 - q, h), at(x + q, y + 1 - q, h))}
        style={{ fill: 'var(--h-green)' }}
      />
      <polygon
        points={pts(
          at(x + q, y + q, h),
          at(x + 1 - q, y + q, h),
          at(x + 1 - q, y + q + 0.1, h),
          at(x + q + 0.1, y + q + 0.1, h),
          at(x + q + 0.1, y + 1 - q, h),
          at(x + q, y + 1 - q, h),
        )}
        style={{ fill: face(tone, 'right') }}
      />
      {(() => {
        const [cx, cy] = at(x + 0.52, y + 0.52, h + 7)
        return <circle cx={cx} cy={cy} r={7} style={{ fill: 'color-mix(in oklab, var(--h-green), var(--iso-shade) 22%)' }} />
      })()}
      <Wall x={x + 0.06} y={y + 0.94} side="left">
        {[4, 14, 24].map((u) => (
          <path key={u} className="win" d={arch(u, 10, 6, 12)} />
        ))}
      </Wall>
      <Wall x={x + 0.94} y={y + 0.94} side="right">
        {[4, 14, 24].map((u) => (
          <path key={u} className="win" d={arch(u, 10, 6, 12)} />
        ))}
      </Wall>
    </>
  )
}

function Souk({ x, y, tone }: Building) {
  const n = 6
  return (
    <>
      <Box x={x + 0.14} y={y + 0.14} w={0.72} d={0.72} h={15} tone="sand" />
      <Wall x={x + 0.14} y={y + 0.86} side="left">
        <path className="win" d={arch(5, 0, 8, 11)} />
        <path className="win" d={arch(16, 0, 8, 11)} />
      </Wall>
      {Array.from({ length: n }, (_, i) => {
        const a = 0.04 + (i * 0.92) / n
        const b = 0.04 + ((i + 1) * 0.92) / n
        return (
          <polygon
            key={i}
            points={pts(at(x + a, y + 0.04, 27), at(x + b, y + 0.04, 27), at(x + b, y + 0.98, 17), at(x + a, y + 0.98, 17))}
            style={{ fill: i % 2 ? 'color-mix(in oklab, var(--surface), var(--h-sand) 30%)' : `var(--h-${tone})` }}
          />
        )
      })}
    </>
  )
}

function Palm({ x, y, h = 38 }: Building) {
  const [a, b] = at(x + 0.5, y + 0.5)
  const leaf = 'color-mix(in oklab, var(--h-green), var(--iso-shade) 18%)'
  return (
    <>
      <ellipse cx={a} cy={b} rx={9} ry={4.5} style={{ fill: 'var(--iso-shade)', opacity: 0.12 }} />
      <path
        d={`M${a} ${b}q4 ${-h / 2} 1 ${-h}`}
        fill="none"
        strokeWidth={3.4}
        strokeLinecap="round"
        style={{ stroke: 'color-mix(in oklab, var(--h-clay), var(--iso-shade) 35%)' }}
      />
      {[-17, -11, 11, 17, -3, 4].map((dx, i) => (
        <path
          key={dx}
          d={`M${a + 1} ${b - h}q${dx * 0.6} ${i > 3 ? -15 : -9} ${dx} ${i > 3 ? -10 : Math.abs(dx) > 12 ? 8 : -3}`}
          fill="none"
          strokeWidth={4}
          strokeLinecap="round"
          style={{ stroke: i % 2 ? 'var(--h-green)' : leaf }}
        />
      ))}
    </>
  )
}

function Gate({ x, y, tone }: Building) {
  return (
    <>
      <Box x={x + 0.02} y={y + 0.3} w={0.96} d={0.4} h={52} tone={tone} />
      <Wall x={x + 0.02} y={y + 0.7} side="left">
        <rect x={3} y={-48} width={32.4} height={45} rx={1} style={{ fill: 'var(--h-blue)' }} />
        <path className="win" d={arch(9, 0, 20, 38)} />
      </Wall>
      {[0.06, 0.28, 0.5, 0.72].map((i) => (
        <Box key={i} x={x + i} y={y + 0.3} w={0.12} d={0.4} h={6} z={52} tone={tone} />
      ))}
    </>
  )
}

const KINDS = { house: House, minaret: Minaret, riad: Riad, souk: Souk, palm: Palm, gate: Gate }

export interface Wave {
  x: number
  y: number
  reach: number
}

interface Props {
  size: number
  buildings: Building[]
  /** Each report is a light: where it started and how many cells it has reached. None = everyone asleep. */
  waves?: Wave[]
  onTap?: (x: number, y: number) => void
  title: string
  className?: string
  headroom?: number
}

export function Medina({ size, buildings, waves = [], onTap, title, className, headroom = 112 }: Props) {
  const sorted = useMemo(() => [...buildings].sort((a, b) => a.x + a.y - (b.x + b.y)), [buildings])
  const half = size * X
  const depth = 12
  return (
    <svg
      viewBox={`${-half - 6} ${-headroom} ${half * 2 + 12} ${size * 2 * Y + headroom + depth + 10}`}
      className={`${className ?? ''} ${onTap ? 'tappable' : ''}`}
      role={title ? 'img' : undefined}
      aria-label={title || undefined}
      aria-hidden={title ? undefined : true}
    >
      <polygon
        points={pts(at(0, size), at(size, size), at(size, size, -depth), at(0, size, -depth))}
        style={{ fill: 'var(--ground-edge)' }}
      />
      <polygon
        points={pts(at(size, size), at(size, 0), at(size, 0, -depth), at(size, size, -depth))}
        style={{ fill: 'color-mix(in oklab, var(--ground-edge), var(--iso-shade) 22%)' }}
      />
      <polygon points={pts(at(0, 0), at(size, 0), at(size, size), at(0, size))} style={{ fill: 'var(--ground)' }} />
      {sorted.map((b) => {
        const lights = waves.filter((w) => Math.hypot(b.x - w.x, b.y - w.y) < w.reach)
        const distance = Math.min(...lights.map((w) => Math.hypot(b.x - w.x, b.y - w.y)), 9)
        const Part = KINDS[b.kind]
        return (
          <g
            key={`${b.x}-${b.y}`}
            className={`building ${lights.length ? 'lit' : ''}`}
            onClick={onTap && b.kind !== 'palm' ? () => onTap(b.x, b.y) : undefined}
            style={{ cursor: onTap && b.kind !== 'palm' ? 'pointer' : undefined }}
          >
            <g style={{ ['--d' as string]: `${distance * 110}ms` }} className="[&_.win]:[transition-delay:var(--d)]">
              <Part {...b} />
            </g>
          </g>
        )
      })}
    </svg>
  )
}

const map = (rows: string[], tones: Record<string, Tone>): Building[] =>
  rows.flatMap((row, y) =>
    row.split(' ').flatMap((cell, x): Building[] => {
      const kind = ({ H: 'house', T: 'house', M: 'minaret', R: 'riad', S: 'souk', P: 'palm', G: 'gate' } as Record<string, Kind>)[cell[0]!]
      if (!kind) return []
      return [
        {
          kind,
          x,
          y,
          tone: tones[cell[1] ?? 'c']!,
          h: cell[0] === 'T' ? 66 + ((x * 7 + y * 5) % 3) * 8 : cell[0] === 'H' ? 36 + ((x * 5 + y * 3) % 4) * 6 : undefined,
        },
      ]
    }),
  )
const TONES: Record<string, Tone> = { c: 'clay', b: 'blue', m: 'mint', s: 'sand', k: 'sky', r: 'rose' }

export const NEIGHBOURHOOD = map(
  ['Tk Hk P Tb Hb Tb', 'Hk Mk Hk Hb Rb Hb', 'Hs P . . P Hr', 'Hs Sc . . Sr Tr', 'Tc Rc P Sm Mr Hr', 'Hc Hc Gs Hm Rm Hm'],
  TONES,
)
export const ISLANDS: { key: string; buildings: Building[] }[] = [
  { key: 'sms', buildings: map(['Hc P Tc', 'Rc . Hc', 'Hc Sc P'], TONES) },
  { key: 'whatsapp', buildings: map(['Tm Hm P', 'P . Mm', 'Hm Rm Hm'], TONES) },
  { key: 'call', buildings: map(['Hs Ms Hs', 'P . Hs', 'Ss Hs P'], TONES) },
  { key: 'bank', buildings: map(['Tb Tb Hb', 'Hb . P', 'P Rb Tb'], TONES) },
  { key: 'link', buildings: map(['Mr Hr P', 'Hr . Tr', 'P Hr Sr'], TONES) },
]
