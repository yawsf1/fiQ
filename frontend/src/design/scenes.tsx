import type { CSSProperties, ReactNode } from 'react'
import { arch, at, Box, CELL, face, Palm, pts, Wall, type Tone } from './Medina'
import type { World } from './tints'

/**
 * One small world per section, drawn with the same light, colours and projection as the medina of the front page.
 * Everything here is decoration: the page title beside it says the same thing in words.
 */
type Paint = Tone | 'green'
const mix = (tone: string, dark: number) => `color-mix(in oklab, var(--h-${tone}), var(--iso-shade) ${dark}%)`
const PAPER = 'color-mix(in oklab, var(--iso-light), var(--h-sky) 12%)'
const SUN = 'var(--saffron)'
const SUN_DARK = 'color-mix(in oklab, var(--saffron), var(--iso-shade) 24%)'
const RED = 'var(--chart-2)'

// ---- pieces -----------------------------------------------------------------------------------------------------------

/** Paints on something flat: the ground, or a top at height z. Forty units are one cell. */
function Flat({ x, y, z = 0, children }: { x: number; y: number; z?: number; children: ReactNode }) {
  const [e, f] = at(x, y, z)
  return <g transform={`matrix(0.866,0.5,-0.866,0.5,${e},${f})`}>{children}</g>
}
interface CylProps {
  x: number
  y: number
  r: number
  h: number
  z?: number
  side: string
  shade: string
  top: string
}
function Cylinder({ x, y, r, h, z = 0, side, shade, top }: CylProps) {
  const [cx, low] = at(x, y, z)
  const rx = r * CELL * 1.2247
  const ry = r * CELL * 0.7071
  return (
    <>
      <path d={`M${cx - rx} ${low - h}V${low}A${rx} ${ry} 0 0 0 ${cx} ${low + ry}V${low - h}z`} style={{ fill: side }} />
      <path d={`M${cx} ${low - h}V${low + ry}A${rx} ${ry} 0 0 0 ${cx + rx} ${low}V${low - h}z`} style={{ fill: shade }} />
      <ellipse cx={cx} cy={low - h} rx={rx} ry={ry} style={{ fill: top }} />
    </>
  )
}
const Drum = ({ tone, ...p }: Omit<CylProps, 'side' | 'shade' | 'top'> & { tone: Paint }) => (
  <Cylinder {...p} side={face(tone, 'left')} shade={face(tone, 'right')} top={face(tone, 'top')} />
)
function Coins({ x, y, n, r = 0.24 }: { x: number; y: number; n: number; r?: number }) {
  return (
    <>
      {Array.from({ length: n }, (_, i) => (
        <Cylinder
          key={i}
          x={x + ((i * 7) % 3) * 0.012}
          y={y}
          z={i * 6}
          r={r}
          h={4.6}
          side={SUN}
          shade={SUN_DARK}
          top="color-mix(in oklab, var(--saffron), var(--iso-light) 38%)"
        />
      ))}
    </>
  )
}
/** Somebody. Tall or small, with hair or a scarf; the clothes carry the colour. */
function Person({
  x,
  y,
  tone,
  scarf,
  size = 1,
  skin = '#d9a27c',
  hair = 'var(--win)',
  phone,
}: {
  x: number
  y: number
  tone: Paint
  scarf?: Paint
  size?: number
  skin?: string
  hair?: string
  phone?: boolean
}) {
  const [cx, cy] = at(x, y)
  return (
    <g transform={`translate(${cx} ${cy}) scale(${size})`}>
      <ellipse rx={13} ry={6} style={{ fill: 'var(--iso-shade)', opacity: 0.16 }} />
      <path d="M-11 0C-12 -18 -10 -33 0 -34V5C-6 5 -11 3 -11 0z" style={{ fill: face(tone, 'left') }} />
      <path d="M11 0C12 -18 10 -33 0 -34V5C6 5 11 3 11 0z" style={{ fill: face(tone, 'right') }} />
      {scarf ? (
        <>
          <path d="M-10.5 -40C-11 -55 11 -55 10.5 -40C11 -32 7 -27 0 -26C-7 -27 -11 -32 -10.5 -40z" style={{ fill: face(scarf, 'left') }} />
          <ellipse cx={-1} cy={-41} rx={6.2} ry={7} fill={skin} />
        </>
      ) : (
        <>
          <circle cy={-42} r={8.6} fill={skin} />
          <path d="M-9 -41C-10 -54 10 -55 9 -41C6 -46 0 -48 -4 -46C-7 -45 -8 -43 -9 -41z" style={{ fill: hair }} />
        </>
      )}
      {phone && (
        <g>
          <path d="M-9 -22Q-12 -15 -4 -15" fill="none" strokeWidth={5} strokeLinecap="round" style={{ stroke: mix(tone, 14) }} />
          <rect x={-7} y={-25} width={8} height={13} rx={1.5} style={{ fill: 'var(--win)' }} />
          <rect x={-5.8} y={-23.4} width={5.6} height={9} rx={0.6} style={{ fill: SUN }} />
        </g>
      )}
    </g>
  )
}
/** A standing slab with something on its front: a phone, a window, a board. */
function Slab({
  x,
  y,
  w,
  h,
  d = 0.14,
  z = 0,
  tone = 'sky',
  children,
}: {
  x: number
  y: number
  w: number
  h: number
  d?: number
  z?: number
  tone?: string
  children?: ReactNode
}) {
  return (
    <>
      <Box x={x} y={y} w={w} d={d} h={h} z={z} tone={tone} />
      <Wall x={x} y={y + d} side="left">
        <g transform={`translate(0 ${-z})`}>{children}</g>
      </Wall>
    </>
  )
}
const Body = 'win-solid'
function Phone({ x, y, w = 1.15, h = 92, children }: { x: number; y: number; w?: number; h?: number; children?: ReactNode }) {
  const u = w * CELL
  return (
    <g style={{ ['--h-case' as string]: 'var(--win)' } as CSSProperties}>
      <Slab x={x} y={y} w={w} h={h} tone="case">
        <rect className={Body} x={3} y={-h + 4} width={u - 6} height={h - 8} rx={2.5} style={{ fill: PAPER }} />
        <rect x={u / 2 - 6} y={-h + 7} width={12} height={2.6} rx={1.3} style={{ fill: 'var(--win)' }} />
        {children}
      </Slab>
    </g>
  )
}
const Lines = ({ x, y, w, n = 2, fill }: { x: number; y: number; w: number; n?: number; fill: string }) => (
  <>
    {Array.from({ length: n }, (_, i) => (
      <rect key={i} x={x} y={y + i * 5} width={i === n - 1 ? w * 0.6 : w} height={2.2} rx={1.1} style={{ fill }} />
    ))}
  </>
)
/** A gabled roof; the ridge runs away from the viewer on the left. */
function Roof({ x, y, w, d, z, h, tone }: { x: number; y: number; w: number; d: number; z: number; h: number; tone: Paint }) {
  const m = x + w / 2
  return (
    <>
      <polygon points={pts(at(x, y + d, z), at(x, y, z), at(m, y, z + h), at(m, y + d, z + h))} style={{ fill: face(tone, 'top') }} />
      <polygon
        points={pts(at(x + w, y + d, z), at(x + w, y, z), at(m, y, z + h), at(m, y + d, z + h))}
        style={{ fill: face(tone, 'right') }}
      />
      <polygon points={pts(at(x, y + d, z), at(x + w, y + d, z), at(m, y + d, z + h))} style={{ fill: face(tone, 'left') }} />
    </>
  )
}
export function Bank({
  x,
  y,
  w = 1.9,
  d = 1.5,
  h = 52,
  tone = 'blue',
}: {
  x: number
  y: number
  w?: number
  d?: number
  h?: number
  tone?: Paint
}) {
  const front = Math.max(3, Math.round(w * 2.4))
  const side = Math.max(2, Math.round(d * 2.2))
  const [cx, cy] = at(x + w / 2, y + d + 0.06, h + 20)
  return (
    <>
      <Box x={x - 0.14} y={y - 0.14} w={w + 0.28} d={d + 0.28} h={5} tone="sand" />
      <Box x={x - 0.05} y={y - 0.05} w={w + 0.1} d={d + 0.1} h={5} z={5} tone="sand" />
      <Box x={x + 0.1} y={y + 0.1} w={w - 0.2} d={d - 0.2} h={h - 10} z={10} tone={tone} />
      <Wall x={x + 0.1} y={y + d - 0.1} side="left">
        <path className="win" d={arch(((w - 0.2) * CELL) / 2 - 7, 10, 14, 27)} />
      </Wall>
      {Array.from({ length: side }, (_, i) => (
        <Drum key={i} x={x + w - 0.08} y={y + 0.16 + (i * (d - 0.32)) / (side - 1)} r={0.065} z={10} h={h - 10} tone="sky" />
      ))}
      {Array.from({ length: front }, (_, i) => (
        <Drum key={i} x={x + 0.1 + (i * (w - 0.2)) / (front - 1)} y={y + d - 0.06} r={0.07} z={10} h={h - 10} tone="sky" />
      ))}
      <Box x={x - 0.06} y={y - 0.06} w={w + 0.12} d={d + 0.12} h={7} z={h} tone={tone} />
      <Roof x={x - 0.06} y={y - 0.06} w={w + 0.12} d={d + 0.12} z={h + 7} h={24} tone={tone} />
      <circle cx={cx} cy={cy} r={5} style={{ fill: SUN }} />
    </>
  )
}
const Bubble = ({
  x,
  y,
  w,
  h = 26,
  fill,
  children,
  tail = 'left',
  delay = 0,
}: {
  x: number
  y: number
  w: number
  h?: number
  fill: string
  children?: ReactNode
  tail?: 'left' | 'right'
  delay?: number
}) => (
  <g className="afloat" style={{ animationDelay: `${delay}s` }}>
    <path
      d={`M${x + 4} ${y}h${w - 8}a4 4 0 0 1 4 4v${h - 8}a4 4 0 0 1 -4 4h${tail === 'right' ? -4 : -(w - 20)}l${tail === 'right' ? '2 9l-12 -9' : '-9 8v-8'}H${x + 4}a4 4 0 0 1 -4 -4v${-(h - 8)}a4 4 0 0 1 4 -4z`}
      style={{ fill, stroke: 'var(--line)', strokeWidth: 0.8 }}
    />
    {children}
  </g>
)
/** A dashed route on the ground, along which something small keeps moving. */
const Route = ({ d, tone = 'var(--accent)' }: { d: string; tone?: string }) => (
  <path className="route" d={d} fill="none" strokeWidth={2.2} style={{ stroke: tone }} />
)
const road = (...p: [number, number][]) =>
  'M' +
  p
    .map(([a, b]) =>
      at(a, b)
        .map((n) => n.toFixed(1))
        .join(' '),
    )
    .join('L')
const Envelope = ({ x, y, w = 34, h = 23 }: { x: number; y: number; w?: number; h?: number }) => (
  <g className="afloat">
    <rect x={x} y={y} width={w} height={h} rx={2} style={{ fill: PAPER, stroke: 'var(--line)', strokeWidth: 0.8 }} />
    <path d={`M${x + 1} ${y + 2}l${w / 2 - 1} ${h * 0.55}l${w / 2 - 1} ${-h * 0.55}`} fill="none" strokeWidth={2} style={{ stroke: RED }} />
  </g>
)
function Sheet({ x, y, z = 0, w = 1, d = 1.3, lines = 6 }: { x: number; y: number; z?: number; w?: number; d?: number; lines?: number }) {
  return (
    <Flat x={x} y={y} z={z}>
      <rect width={w * CELL} height={d * CELL} rx={1.5} style={{ fill: PAPER }} />
      {Array.from({ length: lines }, (_, i) => (
        <rect
          key={i}
          x={5}
          y={7 + i * 7}
          width={w * CELL - (i % 3 === 2 ? 20 : 10)}
          height={2.4}
          rx={1.2}
          style={{ fill: i === 0 ? 'var(--accent)' : 'var(--ink-2)', opacity: i === 0 ? 1 : 0.45 }}
        />
      ))}
    </Flat>
  )
}
function Table({ x, y, w, d, h = 24, tone = 'sand' }: { x: number; y: number; w: number; d: number; h?: number; tone?: Paint }) {
  return (
    <>
      <Box x={x + 0.08} y={y + 0.08} w={w - 0.16} d={d - 0.16} h={h - 5} tone={tone} />
      <Box x={x} y={y} w={w} d={d} h={5} z={h - 5} tone={tone} />
    </>
  )
}
/** Moroccan mint tea: a pot, and a glass for everyone. */
function Tea({ x, y, z }: { x: number; y: number; z: number }) {
  const [a, b] = at(x, y, z)
  return (
    <>
      <path
        d={`M${a - 8} ${b - 1}q-3 -13 8 -14q11 1 8 14q-8 5 -16 0z`}
        style={{ fill: 'color-mix(in oklab, var(--h-sky), var(--iso-light) 45%)' }}
      />
      <path d={`M${a} ${b - 15}q11 1 8 14q-4 2.6 -8 2.6z`} style={{ fill: mix('sky', 18) }} />
      <path
        d={`M${a - 7} ${b - 6}q-7 -2 -9 -9M${a + 8} ${b - 11}q8 1 5 8`}
        fill="none"
        strokeWidth={2.2}
        strokeLinecap="round"
        style={{ stroke: mix('sky', 24) }}
      />
      <circle cx={a} cy={b - 17} r={2.2} style={{ fill: SUN }} />
      <path
        className="steam"
        d={`M${a - 16} ${b - 19}q-4 -5 0 -9t0 -9`}
        fill="none"
        strokeWidth={1.8}
        strokeLinecap="round"
        style={{ stroke: 'var(--ink-2)' }}
      />
      {[
        [-0.42, 0.05],
        [0.05, 0.42],
        [0.4, -0.12],
      ].map(([dx, dy]) => (
        <Cylinder key={dx} x={x + dx!} y={y + dy!} z={z} r={0.07} h={6} side={SUN} shade={SUN_DARK} top="var(--h-green)" />
      ))}
    </>
  )
}
function Rug({ x, y, w, d, tone }: { x: number; y: number; w: number; d: number; tone: Paint }) {
  const [W, D] = [w * CELL, d * CELL]
  return (
    <Flat x={x} y={y}>
      <rect width={W} height={D} rx={2} style={{ fill: `var(--h-${tone})` }} />
      <rect x={5} y={5} width={W - 10} height={D - 10} fill="none" strokeWidth={2} style={{ stroke: SUN }} />
      <path d={`M${W / 2} 11L${W - 11} ${D / 2}L${W / 2} ${D - 11}L11 ${D / 2}z`} fill="none" strokeWidth={2} style={{ stroke: PAPER }} />
    </Flat>
  )
}
function Sofa({ x, y, w, tone }: { x: number; y: number; w: number; tone: Paint }) {
  return (
    <>
      <Box x={x} y={y} w={w} d={0.24} h={32} tone={tone} />
      <Box x={x} y={y + 0.24} w={w} d={0.5} h={15} tone={tone} />
      {Array.from({ length: Math.round(w / 0.75) }, (_, i) => (
        <Box key={i} x={x + 0.06 + i * 0.75} y={y + 0.27} w={0.62} d={0.44} h={4} z={15} tone={i % 2 ? 'sand' : 'clay'} />
      ))}
    </>
  )
}
function Magnifier({ x, y, s = 1 }: { x: number; y: number; s?: number }) {
  return (
    <g transform={`translate(${x} ${y}) scale(${s})`}>
      <g className="afloat">
        <path d="M15 15L31 31" strokeWidth={8} strokeLinecap="round" style={{ stroke: mix('clay', 30) }} />
        <circle r={19} strokeWidth={5} style={{ fill: 'color-mix(in oklab, var(--h-sky), transparent 62%)', stroke: 'var(--accent)' }} />
        <path d="M-9 -6a11 11 0 0 1 7 -6" fill="none" strokeWidth={3} strokeLinecap="round" style={{ stroke: PAPER }} />
      </g>
    </g>
  )
}
const Cross = ({ x, y, s }: { x: number; y: number; s: number }) => (
  <path
    d={`M${x - s / 6} ${y - s / 2}h${s / 3}v${s / 3}h${s / 3}v${s / 3}h${-s / 3}v${s / 3}h${-s / 3}v${-s / 3}h${-s / 3}v${-s / 3}h${s / 3}z`}
    style={{ fill: 'var(--danger)' }}
  />
)
function Bell({ x, y }: { x: number; y: number }) {
  return (
    <g className="ringing" style={{ transformOrigin: `${x}px ${y - 24}px` }}>
      <path d={`M${x - 15} ${y}c5 -5 4 -22 15 -24c11 2 10 19 15 24z`} style={{ fill: SUN }} />
      <path d={`M${x} ${y - 24}c11 2 10 19 15 24h-15z`} style={{ fill: SUN_DARK }} />
      <circle cx={x} cy={y + 2.5} r={3.6} style={{ fill: SUN_DARK }} />
    </g>
  )
}

// ---- worlds -----------------------------------------------------------------------------------------------------------

/** What stands on the ground, from the back to the front, and what the page is tinted with. */
const WORLDS = {
  bank: {
    size: 3.2,
    up: 88,
    draw: () => (
      <>
        <Palm kind="palm" tone="mint" x={0.05} y={2.1} />
        <Bank x={0.65} y={0.45} w={1.95} d={1.55} />
        <Person x={0.95} y={2.75} tone="clay" size={0.72} />
        <Person x={2.75} y={2.6} tone="mint" scarf="rose" size={0.72} />
      </>
    ),
  },
  /** Several banks, one watcher in the middle. */
  network: {
    size: 5.4,
    up: 84,
    draw: () => {
      const [cx, cy] = at(2.7, 2.7, 84)
      return (
        <>
          <Bank x={0.4} y={0.4} w={1.15} d={0.95} h={40} tone="rose" />
          <Bank x={3.85} y={0.4} w={1.15} d={0.95} h={40} tone="mint" />
          <Route d={road([1.6, 1.5], [2.7, 2.7])} tone="var(--danger)" />
          <Route d={road([4.2, 1.6], [2.7, 2.7])} tone="var(--danger)" />
          <Route d={road([1.5, 4.1], [2.7, 2.7])} tone="var(--danger)" />
          <Route d={road([3.8, 3.8], [2.7, 2.7])} />
          <Drum x={2.7} y={2.7} r={0.5} h={8} tone="sand" />
          <Drum x={2.7} y={2.7} r={0.22} h={58} z={8} tone="clay" />
          <Drum x={2.7} y={2.7} r={0.3} h={6} z={66} tone="sand" />
          <circle className="beacon" cx={cx} cy={cy} r={19} style={{ fill: SUN, opacity: 0.45 }} />
          <circle cx={cx} cy={cy} r={11} style={{ fill: SUN }} />
          <Bank x={0.4} y={3.85} w={1.15} d={0.95} h={40} tone="blue" />
          <Bank x={3.95} y={3.95} w={1.15} d={0.95} h={32} tone="sand" />
        </>
      )
    },
  },
  family: {
    size: 3.7,
    up: 58,
    draw: () => (
      <>
        <Rug x={0.6} y={1.05} w={2.5} d={2.2} tone="rose" />
        <Sofa x={0.25} y={0.15} w={3.15} tone="mint" />
        <Person x={0.95} y={1.02} tone="blue" hair={mix('sand', 25)} />
        <Person x={2.3} y={1.02} tone="clay" scarf="sand" />
        <Drum x={1.8} y={2.1} r={0.5} h={15} tone="sand" />
        <Tea x={1.8} y={2.1} z={15} />
        <Person x={0.55} y={2.35} tone="sky" size={0.66} phone />
        <Person x={3.25} y={2.2} tone="green" scarf="rose" size={0.92} />
      </>
    ),
  },
  check: {
    size: 3.2,
    up: 104,
    draw: () => {
      const [a, b] = at(1.55, 1.3)
      return (
        <>
          <Phone x={0.85} y={0.8} w={1.5} h={98}>
            <rect x={8} y={-82} width={34} height={18} rx={3} style={{ fill: 'var(--h-sky)' }} />
            <Lines x={12} y={-77} w={24} fill={PAPER} />
            <rect x={18} y={-58} width={34} height={22} rx={3} style={{ fill: RED }} />
            <Lines x={22} y={-53} w={25} n={3} fill={PAPER} />
            <rect x={8} y={-28} width={44} height={13} rx={3} style={{ fill: 'var(--accent)' }} />
          </Phone>
          <Bubble x={a + 34} y={b - 118} w={46} fill="var(--danger-soft)" tail="left">
            <path d={`M${a + 57} ${b - 112}v8m0 4v.5`} strokeWidth={4} strokeLinecap="round" style={{ stroke: 'var(--danger)' }} />
          </Bubble>
          <Magnifier x={a - 34} y={b - 18} />
          <Person x={2.75} y={2.3} tone="clay" phone size={0.9} />
        </>
      )
    },
  },
  history: {
    size: 2.9,
    up: 84,
    draw: () => (
      <>
        <Box x={0.55} y={0.5} w={1.15} d={0.8} h={78} tone="blue" />
        <Wall x={0.55} y={1.3} side="left">
          {[0, 1, 2].map((i) => (
            <g key={i}>
              <rect x={4} y={-73 + i * 24} width={38} height={20} rx={1.5} style={{ fill: mix('blue', 16) }} />
              <rect x={16} y={-66 + i * 24} width={14} height={4} rx={2} style={{ fill: SUN }} />
            </g>
          ))}
        </Wall>
        <Box x={1.8} y={0.65} w={0.7} d={0.7} h={26} tone="clay" />
        <Sheet x={1.8} y={0.6} z={27} w={0.72} d={0.76} lines={3} />
        <Sheet x={0.5} y={1.6} w={0.9} d={1.05} lines={5} />
        <Person x={2.25} y={2.2} tone="mint" size={0.9} />
      </>
    ),
  },
  radar: {
    size: 3.4,
    up: 92,
    draw: () => {
      const [a, b] = at(1.7, 1.55, 58)
      return (
        <>
          <Flat x={1.7} y={1.7}>
            {[62, 44, 26].map((r) => (
              <circle key={r} r={r} fill="none" strokeWidth={1.8} style={{ stroke: 'var(--h-mint)' }} />
            ))}
            <path className="sweeping" d="M0 0L62 0A62 62 0 0 1 43.8 43.8z" style={{ fill: 'var(--h-mint)', opacity: 0.5 }} />
          </Flat>
          {(
            [
              [0.6, 1.1],
              [2.75, 1.0],
              [2.5, 2.8],
            ] as const
          ).map(([x, y], i) => {
            const [p, q] = at(x, y)
            return <circle key={i} className="beacon" cx={p} cy={q} r={6} style={{ fill: RED, animationDelay: `${i * 0.5}s` }} />
          })}
          <Drum x={1.7} y={1.7} r={0.36} h={9} tone="sand" />
          <Drum x={1.7} y={1.7} r={0.12} h={46} z={9} tone="blue" />
          <path d={`M${a - 30} ${b - 22}A33 33 0 0 0 ${a + 22} ${b + 18}z`} style={{ fill: face('sky', 'left') }} />
          <ellipse cx={a - 4} cy={b - 2} rx={33} ry={14} transform={`rotate(38 ${a - 4} ${b - 2})`} style={{ fill: face('sky', 'top') }} />
          <path d={`M${a - 4} ${b - 2}l14 -22`} strokeWidth={3} style={{ stroke: 'var(--win)' }} />
          <circle className="beacon" cx={a + 11} cy={b - 25} r={5} style={{ fill: SUN }} />
        </>
      )
    },
  },
  aid: {
    size: 3.1,
    up: 70,
    draw: () => (
      <>
        <Box x={0.75} y={0.7} w={1.5} d={0.75} h={46} tone="sand" />
        <Wall x={0.75} y={1.45} side="left">
          <rect x={14} y={-42} width={32} height={38} rx={3} style={{ fill: PAPER }} />
          <Cross x={30} y={-23} s={26} />
        </Wall>
        <Wall x={2.25} y={1.45} side="right">
          <rect x={5} y={-29} width={20} height={4} rx={2} style={{ fill: SUN }} />
        </Wall>
        <Flat x={0.75} y={0.7} z={46}>
          <path d="M20 15q0 -9 10 -9t10 9" fill="none" strokeWidth={5} style={{ stroke: mix('clay', 35) }} />
        </Flat>
        <Flat x={0.95} y={2.35}>
          <circle r={19} fill="none" strokeWidth={11} style={{ stroke: PAPER }} />
          <circle r={19} fill="none" strokeWidth={11} strokeDasharray="14.92 14.92" style={{ stroke: RED }} />
        </Flat>
        <Person x={2.55} y={2.1} tone="blue" phone size={0.94} />
      </>
    ),
  },
  mail: {
    size: 2.8,
    up: 82,
    draw: () => {
      const [a, b] = at(1.35, 1.3, 62)
      return (
        <>
          <Palm kind="palm" tone="mint" x={0.05} y={1.7} h={30} />
          <Drum x={1.35} y={1.35} r={0.28} h={5} tone="sand" />
          <Drum x={1.35} y={1.35} r={0.07} h={30} z={5} tone="clay" />
          <Box x={0.9} y={1} w={0.95} d={0.7} h={26} z={33} tone="blue" />
          <Wall x={0.9} y={1.7} side="left">
            <rect x={8} y={-50} width={22} height={4.4} rx={2} style={{ fill: 'var(--win)' }} />
          </Wall>
          <Wall x={1.85} y={1.7} side="right">
            <path d="M8 -44v-22h11v8h-8v14z" style={{ fill: RED }} />
          </Wall>
          <Envelope x={a - 48} y={b - 24} />
          <Bell x={a + 42} y={b + 20} />
        </>
      )
    },
  },
  settings: {
    size: 2.8,
    up: 62,
    draw: () => (
      <>
        <Box x={0.35} y={0.45} w={2.1} d={0.45} h={52} tone="sky" />
        <Wall x={0.35} y={0.9} side="left">
          {[0, 1, 2].map((i) => (
            <g key={i}>
              <rect x={8} y={-44 + i * 14} width={48} height={4} rx={2} style={{ fill: mix('sky', 45) }} />
              <circle cx={18 + ((i * 17) % 34)} cy={-42 + i * 14} r={5} style={{ fill: SUN }} />
              <rect x={64} y={-46 + i * 14} width={14} height={8} rx={4} style={{ fill: i === 1 ? mix('sky', 45) : 'var(--accent)' }} />
              <circle cx={i === 1 ? 68 : 74} cy={-42 + i * 14} r={2.8} style={{ fill: PAPER }} />
            </g>
          ))}
        </Wall>
        <Person x={0.8} y={2.05} tone="clay" size={0.88} />
        <Drum x={2} y={1.95} r={0.36} h={20} tone="mint" />
        <Drum x={2} y={1.95} r={0.16} h={9} z={20} tone="clay" />
      </>
    ),
  },
  coins: {
    size: 2.9,
    up: 62,
    draw: () => (
      <>
        <Coins x={0.75} y={0.75} n={4} r={0.3} />
        <Coins x={1.55} y={0.8} n={7} r={0.3} />
        <Coins x={2.3} y={0.95} n={10} r={0.3} />
        <Table x={0.35} y={1.55} w={1.25} d={0.8} h={22} tone="blue" />
        <Sheet x={0.45} y={1.6} z={23} w={0.62} d={0.62} lines={3} />
        <Person x={2.35} y={2.15} tone="mint" scarf="clay" size={0.9} />
      </>
    ),
  },
  /** Somebody at a bank picks up the phone and calls a client back. */
  alerts: {
    size: 3.1,
    up: 78,
    draw: () => {
      const [a, b] = at(0.95, 1.4, 30)
      const [c, d] = at(2.4, 1.1)
      return (
        <>
          <Slab x={1.7} y={0.35} w={1.1} h={62} tone="sky">
            <rect x={4} y={-57} width={36} height={52} rx={2} style={{ fill: PAPER }} />
            <Lines x={8} y={-50} w={28} n={4} fill="var(--ink-2)" />
            <rect x={8} y={-24} width={28} height={12} rx={2} style={{ fill: 'var(--danger)' }} />
          </Slab>
          <Person x={1.15} y={0.85} tone="blue" />
          <Table x={0.35} y={1.1} w={1.7} d={0.75} h={27} />
          <path d={`M${a - 16} ${b + 2}q0 -11 16 -11t16 11q0 4 -6 3l-3 -5h-14l-3 5q-6 1 -6 -3z`} style={{ fill: 'var(--danger)' }} />
          {[0, 1].map((i) => (
            <path
              key={i}
              className="beacon"
              d={`M${a - 22 - i * 6} ${b - 8 + i * 2}q3 -9 11 -13`}
              fill="none"
              strokeWidth={2.6}
              strokeLinecap="round"
              style={{ stroke: 'var(--danger)', animationDelay: `${i * 0.25}s` }}
            />
          ))}
          <Coins x={2.4} y={2.2} n={5} />
          <path
            d={`M${c - 38} ${d + 12}v-30l17 7l-17 7`}
            strokeWidth={2.4}
            strokeLinejoin="round"
            style={{ fill: 'var(--danger)', stroke: 'var(--danger)' }}
          />
        </>
      )
    },
  },
  /** A payment meets a barrier before it leaves. */
  gate: {
    size: 3.4,
    up: 66,
    draw: () => {
      const [a, b] = at(1.3, 2.35, 34)
      const [c, d] = at(1.3, 0.85, 34)
      return (
        <>
          <Flat x={0} y={1.15}>
            <rect width={136} height={42} style={{ fill: mix('sand', 22) }} />
            <path d="M4 21H132" strokeWidth={2.4} strokeDasharray="9 8" style={{ stroke: PAPER }} />
          </Flat>
          <Box x={1.1} y={0.55} w={0.4} d={0.4} h={40} tone="blue" />
          <circle className="beacon" cx={at(1.3, 0.75, 46)[0]} cy={at(1.3, 0.75, 46)[1]} r={6} style={{ fill: RED }} />
          <Coins x={0.55} y={1.65} n={3} />
          <path d={`M${c} ${d}L${a} ${b}`} strokeWidth={7} strokeLinecap="round" style={{ stroke: PAPER }} />
          <path d={`M${c} ${d}L${a} ${b}`} strokeWidth={7} strokeDasharray="9 9" style={{ stroke: 'var(--danger)' }} />
          <Box x={1.15} y={2.3} w={0.3} d={0.3} h={30} tone="blue" />
          <Coins x={2.35} y={1.65} n={2} />
          <Person x={2.4} y={2.75} tone="clay" size={0.86} />
        </>
      )
    },
  },
  simulator: {
    size: 3.1,
    up: 98,
    draw: () => (
      <>
        <Phone x={0.7} y={0.7} w={1.35} h={92}>
          <rect x={7} y={-76} width={40} height={16} rx={2.5} style={{ fill: 'var(--accent)' }} />
          <Lines x={11} y={-71} w={24} fill={PAPER} />
          <Lines x={7} y={-52} w={40} n={3} fill="var(--ink-2)" />
          <rect x={7} y={-30} width={40} height={14} rx={2.5} style={{ fill: SUN }} />
        </Phone>
        <Flat x={0.55} y={1.75}>
          <rect width={50} height={31} rx={3} style={{ fill: 'var(--accent)' }} />
          <rect y={6} width={50} height={6} style={{ fill: 'var(--win)' }} />
          <rect x={5} y={18} width={9} height={7} rx={1} style={{ fill: SUN }} />
        </Flat>
        <Coins x={2.4} y={2.2} n={4} />
      </>
    ),
  },
  vault: {
    size: 2.9,
    up: 74,
    draw: () => {
      const [a, b] = at(2.15, 1.7, 26)
      return (
        <>
          <Box x={0.45} y={0.4} w={1.5} d={1.1} h={68} tone="blue" />
          <Wall x={0.45} y={1.5} side="left">
            <rect x={6} y={-61} width={48} height={54} rx={2} style={{ fill: mix('blue', 18) }} />
            <circle cx={30} cy={-34} r={14} style={{ fill: 'color-mix(in oklab, var(--h-sky), var(--iso-light) 35%)' }} />
            <path
              d="M30 -46v24M18 -34h24M21.6 -42.4l16.8 16.8M38.4 -42.4l-16.8 16.8"
              strokeWidth={2.4}
              style={{ stroke: mix('blue', 45) }}
            />
            <circle cx={30} cy={-34} r={4.5} style={{ fill: SUN }} />
          </Wall>
          <g className="afloat" fill="none" strokeWidth={6} style={{ stroke: SUN }}>
            <circle cx={a} cy={b - 6} r={9} />
            <path d={`M${a + 6} ${b + 1}l24 20m-9 -7l5 -6m1 12l5 -6`} strokeLinecap="round" />
          </g>
        </>
      )
    },
  },
  book: {
    size: 2.9,
    up: 52,
    draw: () => (
      <>
        <Box x={1.75} y={0.35} w={0.8} d={1} h={9} tone="rose" />
        <Box x={1.8} y={0.42} w={0.75} d={0.95} h={9} z={9} tone="mint" />
        <Box x={1.72} y={0.38} w={0.8} d={0.95} h={9} z={18} tone="blue" />
        <Box x={0.3} y={1.05} w={2} d={1.35} h={5} tone="clay" />
        <Sheet x={0.38} y={1.1} z={7} w={0.9} d={1.24} lines={6} />
        <Sheet x={1.32} y={1.1} z={7} w={0.9} d={1.24} lines={6} />
        <Person x={0.7} y={0.7} tone="mint" size={0.86} />
      </>
    ),
  },
  team: {
    size: 3.2,
    up: 56,
    draw: () => (
      <>
        <Person x={0.95} y={0.75} tone="blue" />
        <Person x={2.05} y={0.75} tone="clay" scarf="sand" />
        <Table x={0.55} y={1.15} w={2} d={0.95} h={25} />
        <Slab x={0.8} y={1.4} w={0.5} h={18} z={25} d={0.06} tone="sky" />
        <Slab x={1.75} y={1.4} w={0.5} h={18} z={25} d={0.06} tone="sky" />
        <Person x={0.85} y={2.6} tone="rose" size={0.92} hair={mix('clay', 40)} />
        <Person x={2.6} y={2.45} tone="mint" size={0.92} />
      </>
    ),
  },
  /** Claims pinned on a board, waiting for somebody to read them. */
  board: {
    size: 3,
    up: 78,
    draw: () => (
      <>
        <Slab x={0.35} y={0.55} w={2.1} h={70} tone="clay">
          <rect x={4} y={-66} width={76} height={58} rx={1} style={{ fill: 'color-mix(in oklab, var(--h-sand), var(--iso-light) 25%)' }} />
          {(
            [
              [9, -60, 'var(--h-sky)'],
              [34, -62, 'var(--h-rose)'],
              [58, -58, PAPER],
              [12, -34, PAPER],
              [38, -32, 'var(--h-mint)'],
            ] as const
          ).map(([x, y, c], i) => (
            <g key={i}>
              <rect x={x} y={y} width={18} height={20} rx={1} style={{ fill: c }} />
              <circle cx={x + 9} cy={y + 2.5} r={2} style={{ fill: 'var(--danger)' }} />
            </g>
          ))}
          <path d="M18 -57L43 -59L47 -29" fill="none" strokeWidth={1.4} style={{ stroke: 'var(--danger)' }} />
        </Slab>
        <Person x={1.1} y={1.75} tone="blue" />
        <Person x={2.35} y={1.95} tone="mint" scarf="rose" size={0.94} />
      </>
    ),
  },
  /** A present nobody sent. */
  gift: {
    size: 2.7,
    up: 84,
    draw: () => {
      const [a, b] = at(1.35, 1.35, 46)
      return (
        <>
          <Box x={0.7} y={0.7} w={1.3} d={1.3} h={38} tone="rose" />
          <Wall x={0.7} y={2} side="left">
            <rect x={21} y={-38} width={10} height={38} style={{ fill: SUN }} />
          </Wall>
          <Wall x={2} y={2} side="right">
            <rect x={21} y={-38} width={10} height={38} style={{ fill: SUN_DARK }} />
          </Wall>
          <Box x={0.62} y={0.62} w={1.46} d={1.46} h={8} z={38} tone="rose" />
          <Flat x={0.62} y={0.62} z={46}>
            <path d="M24 0h10v58.4h-10zM0 24v10h58.4v-10z" style={{ fill: SUN }} />
          </Flat>
          <path
            d={`M${a} ${b}c-32 -4 -26 -30 0 -6c26 -24 32 2 0 6z`}
            strokeWidth={5}
            strokeLinejoin="round"
            style={{ fill: SUN_DARK, stroke: SUN }}
          />
          <Coins x={2.35} y={0.6} n={3} r={0.2} />
        </>
      )
    },
  },
  scales: {
    size: 2.8,
    up: 86,
    draw: () => {
      const [a, b] = at(1.4, 1.4)
      return (
        <>
          <Drum x={1.4} y={1.4} r={0.6} h={7} tone="sand" />
          <Drum x={1.4} y={1.4} r={0.42} h={7} z={7} tone="sand" />
          <Drum x={1.4} y={1.4} r={0.075} h={58} z={14} tone="clay" />
          <g className="weighing" style={{ transformOrigin: `${a}px ${b - 72}px` }}>
            <path d={`M${a - 40} ${b - 72}H${a + 40}`} strokeWidth={4.5} strokeLinecap="round" style={{ stroke: mix('clay', 25) }} />
            {[-40, 40].map((o) => (
              <g key={o}>
                <path d={`M${a + o} ${b - 72}l-13 27h26z`} fill="none" strokeWidth={1.4} style={{ stroke: 'var(--ink-2)' }} />
                <path d={`M${a + o - 16} ${b - 45}h32q-3 11 -16 11t-16 -11z`} style={{ fill: SUN }} />
              </g>
            ))}
          </g>
          <circle cx={a} cy={b - 74} r={5.5} style={{ fill: SUN }} />
        </>
      )
    },
  },
  /** The mark a swindler leaves behind. */
  trace: {
    size: 2.9,
    up: 58,
    draw: () => {
      const [a, b] = at(1.35, 1.35, 12)
      return (
        <>
          <Box x={0.45} y={0.45} w={1.9} d={1.9} h={8} tone="sky" />
          <Flat x={1.4} y={1.4} z={8}>
            {[7, 13, 19, 25].map((r) => (
              <path
                key={r}
                d={`M${-r} 6V0A${r} ${r} 0 0 1 ${r} 0V${10 - r / 6}`}
                fill="none"
                strokeWidth={2.8}
                strokeLinecap="round"
                style={{ stroke: 'var(--win)' }}
              />
            ))}
          </Flat>
          <Magnifier x={a + 18} y={b - 30} s={1.25} />
        </>
      )
    },
  },
  servers: {
    size: 3,
    up: 84,
    draw: () => (
      <>
        {(
          [
            [0.4, 'blue'],
            [1.15, 'sky'],
            [1.9, 'blue'],
          ] as const
        ).map(([x, tone], n) => (
          <g key={x}>
            <Box x={x} y={0.6} w={0.66} d={0.95} h={76 - n * 9} tone={tone} />
            <Wall x={x} y={1.55} side="left">
              {Array.from({ length: 5 - (n === 2 ? 1 : 0) }, (_, i) => (
                <g key={i}>
                  <rect x={3} y={-70 + n * 9 + i * 13} width={20.4} height={9} rx={1} style={{ fill: mix(tone, 34) }} />
                  <circle
                    className="blinking"
                    cx={18.5}
                    cy={-65.5 + n * 9 + i * 13}
                    r={1.8}
                    style={{ fill: i === 2 && n === 1 ? SUN : 'var(--h-mint)', animationDelay: `${((i * 3 + n * 5) % 7) / 3}s` }}
                  />
                </g>
              ))}
            </Wall>
          </g>
        ))}
        <Person x={1.6} y={2.45} tone="clay" size={0.9} />
      </>
    ),
  },
  lock: {
    size: 2.6,
    up: 78,
    draw: () => {
      const [a, b] = at(1.3, 1.25, 44)
      return (
        <>
          <path
            d={`M${a - 17} ${b + 4}V${b - 14}a17 17 0 0 1 34 0V${b + 4}`}
            fill="none"
            strokeWidth={8}
            style={{ stroke: mix('sky', 22) }}
          />
          <Box x={0.65} y={0.95} w={1.3} d={0.6} h={44} tone="blue" />
          <Wall x={0.65} y={1.55} side="left">
            <circle cx={26} cy={-26} r={6} style={{ fill: SUN }} />
            <path d="M24 -24h4l2 13h-8z" style={{ fill: SUN }} />
          </Wall>
        </>
      )
    },
  },
  /** Nobody has built here yet. */
  empty: {
    size: 2.8,
    up: 60,
    draw: () => (
      <>
        <Palm kind="palm" tone="mint" x={0.2} y={0.3} h={46} />
        <Slab x={1.1} y={1.1} w={0.95} h={26} z={18} d={0.1} tone="sand">
          <text x={19} y={-7} textAnchor="middle" fontSize={20} fontWeight={700} style={{ fill: 'var(--win)' }}>
            ?
          </text>
        </Slab>
        <Box x={1.5} y={1.2} w={0.09} d={0.05} h={18} tone="clay" />
        <Palm kind="palm" tone="mint" x={1.7} y={1.6} h={24} />
      </>
    ),
  },

  // ---- the five ways a scam arrives
  sms: {
    size: 3,
    up: 104,
    draw: () => {
      const [a, b] = at(1.5, 1.2)
      return (
        <>
          <Phone x={0.8} y={0.85} w={1.4} h={88}>
            <Lines x={8} y={-70} w={38} n={3} fill="var(--ink-2)" />
            <rect x={8} y={-48} width={40} height={26} rx={3} style={{ fill: 'var(--h-clay)' }} />
            <Lines x={12} y={-43} w={30} n={3} fill={PAPER} />
          </Phone>
          <Bubble x={a + 20} y={b - 104} w={54} fill={PAPER}>
            <Lines x={a + 27} y={b - 97} w={38} n={2} fill={RED} />
          </Bubble>
          <Box x={2.25} y={2} w={0.55} d={0.55} h={20} tone="clay" />
          <Flat x={2.25} y={2} z={20}>
            <path d="M9 0h4v22h-4z" style={{ fill: SUN }} />
          </Flat>
        </>
      )
    },
  },
  whatsapp: {
    size: 3,
    up: 104,
    draw: () => {
      const [a, b] = at(1.5, 1.2)
      return (
        <>
          <Person x={0.55} y={1.6} tone="green" phone />
          <Person x={2.1} y={0.7} tone="mint" scarf="sand" phone />
          <Route d={road([0.8, 1.6], [2, 0.9])} tone="var(--h-green)" />
          <Bubble x={a - 62} y={b - 98} w={48} fill="var(--h-mint)" tail="left">
            <text x={a - 38} y={b - 80} textAnchor="middle" fontSize={13} fontWeight={700} style={{ fill: 'var(--win)' }}>
              482…
            </text>
          </Bubble>
          <Bubble x={a + 14} y={b - 116} w={48} fill={PAPER} tail="right" delay={0.8}>
            {[0, 1, 2].map((i) => (
              <circle key={i} cx={a + 28 + i * 10} cy={b - 103} r={2.8} style={{ fill: 'var(--h-green)' }} />
            ))}
          </Bubble>
          <Flat x={1.35} y={2.15}>
            <rect width={36} height={24} rx={3} style={{ fill: 'var(--h-green)' }} />
            <path d="M10 12l6 6l11 -12" fill="none" strokeWidth={4} style={{ stroke: PAPER }} />
          </Flat>
        </>
      )
    },
  },
  call: {
    size: 3,
    up: 92,
    draw: () => {
      const [a, b] = at(2.05, 1.6, 34)
      return (
        <>
          <Box x={0.4} y={0.4} w={0.95} d={0.95} h={78} tone="sand" />
          <Wall x={0.4} y={1.35} side="left">
            <rect x={5} y={-70} width={28} height={64} rx={1} style={{ fill: 'color-mix(in oklab, var(--h-sky), var(--iso-light) 30%)' }} />
            <path d="M14 -46h9v14h-9z" style={{ fill: 'var(--win)' }} />
          </Wall>
          <Box x={0.34} y={0.34} w={1.07} d={1.07} h={7} z={78} tone="clay" />
          <Person x={2.05} y={1.75} tone="blue" />
          <path d={`M${a + 11} ${b - 14}q6 3 3 15`} fill="none" strokeWidth={5} strokeLinecap="round" style={{ stroke: 'var(--win)' }} />
          {[0, 1, 2].map((i) => (
            <path
              key={i}
              className="beacon"
              d={`M${a + 21 + i * 7} ${b - 18 - i * 3}q5 ${9 + i * 2} 0 ${18 + i * 5}`}
              fill="none"
              strokeWidth={2.6}
              strokeLinecap="round"
              style={{ stroke: RED, animationDelay: `${i * 0.2}s` }}
            />
          ))}
        </>
      )
    },
  },
  transfer: {
    size: 3,
    up: 82,
    draw: () => (
      <>
        <Bank x={0.4} y={0.35} w={1.5} d={1.15} h={46} />
        <Route d={road([1.2, 1.8], [1.2, 2.5], [2.4, 2.5], [2.4, 1.6])} tone="var(--danger)" />
        <Coins x={2.45} y={1.25} n={4} />
        <Coins x={0.75} y={2.45} n={2} />
      </>
    ),
  },
  link: {
    size: 3,
    up: 88,
    draw: () => (
      <>
        <Slab x={0.4} y={0.8} w={2} h={72} tone="rose">
          <rect x={3} y={-69} width={74} height={62} rx={2} style={{ fill: PAPER }} />
          <rect x={3} y={-69} width={74} height={12} rx={2} style={{ fill: 'var(--win)' }} />
          {[0, 1, 2].map((i) => (
            <circle key={i} cx={9 + i * 6} cy={-63} r={1.8} style={{ fill: [RED, SUN, 'var(--h-mint)'][i] }} />
          ))}
          <rect x={30} y={-66} width={42} height={6} rx={3} style={{ fill: PAPER }} />
          <Lines x={11} y={-48} w={34} n={3} fill="var(--ink-2)" />
          <rect x={11} y={-27} width={32} height={12} rx={2} style={{ fill: RED }} />
          <path d="M60 -50v18a7 7 0 0 1 -14 0l5 4" fill="none" strokeWidth={3.2} strokeLinecap="round" style={{ stroke: 'var(--win)' }} />
        </Slab>
        <Person x={1.7} y={2.15} tone="mint" phone size={0.9} />
      </>
    ),
  },
} satisfies Record<World, { size: number; up: number; draw: () => ReactNode }>

/** The world on its own piece of ground. */
export function Scene({ name, className, ground = true }: { name: World; className?: string; ground?: boolean }) {
  const { size, up, draw } = WORLDS[name]
  const half = size * 0.866 * CELL
  const edge = 9
  return (
    <svg
      viewBox={`${-half - 4} ${-up} ${half * 2 + 8} ${size * CELL + up + edge + 6}`}
      className={className}
      aria-hidden="true"
      data-scene={name}
    >
      {ground && (
        <>
          <polygon
            points={pts(at(0, size), at(size, size), at(size, size, -edge), at(0, size, -edge))}
            style={{ fill: 'var(--ground-edge)' }}
          />
          <polygon
            points={pts(at(size, size), at(size, 0), at(size, 0, -edge), at(size, size, -edge))}
            style={{ fill: 'color-mix(in oklab, var(--ground-edge), var(--iso-shade) 22%)' }}
          />
          <polygon points={pts(at(0, 0), at(size, 0), at(size, size), at(0, size))} style={{ fill: 'var(--ground)' }} />
        </>
      )}
      {draw()}
    </svg>
  )
}

export interface TownBank {
  name: string
  amount?: string
  status: string
  state: 'idle' | 'paid' | 'warned' | 'held' | 'alerted'
}
const PLACES = [
  { x: 0.35, y: 5.45 },
  { x: 0.35, y: 0.35 },
  { x: 5.45, y: 0.35 },
  { x: 5.45, y: 5.55 },
] as const
const ROOFS = { idle: 'sky', paid: 'blue', warned: 'sand', held: 'rose', alerted: 'rose' } as const
const CHIP = {
  idle: ['var(--surface)', 'var(--line)', 'var(--ink-2)'],
  paid: ['var(--surface)', 'var(--accent)', 'var(--safe)'],
  warned: ['var(--warn-soft)', 'var(--warn)', 'var(--warn)'],
  held: ['var(--danger-soft)', 'var(--danger)', 'var(--danger)'],
  alerted: ['var(--danger-soft)', 'var(--danger)', 'var(--danger)'],
} as const

/** Four banks around one account. Each sees its own payment; the tower in the middle sees them all. The same words are in the list beside it. */
export function BankTown({ banks, className }: { banks: TownBank[]; className?: string }) {
  const size = 7.2
  const half = size * 0.866 * CELL
  const paid = banks.filter((b) => b.state !== 'idle').length
  const awake = banks.some((b) => b.state !== 'idle' && b.state !== 'paid')
  const [tx, ty] = at(4, 1.9, 104)
  const drawn = banks.slice(0, 4).map((b, i) => ({ ...b, ...PLACES[i]! }))
  const far = [...drawn].sort((a, b) => a.x + a.y - (b.x + b.y))
  const house = (b: (typeof drawn)[number]) => <Bank key={b.name} x={b.x} y={b.y} w={1.4} d={1.2} h={56} tone={ROOFS[b.state]} />
  return (
    <svg viewBox={`${-half - 24} -130 ${half * 2 + 48} ${size * CELL + 186}`} className={cxTown(className)} aria-hidden="true">
      <polygon points={pts(at(0, size), at(size, size), at(size, size, -9), at(0, size, -9))} style={{ fill: 'var(--ground-edge)' }} />
      <polygon
        points={pts(at(size, size), at(size, 0), at(size, 0, -9), at(size, size, -9))}
        style={{ fill: 'color-mix(in oklab, var(--ground-edge), var(--iso-shade) 22%)' }}
      />
      <polygon points={pts(at(0, 0), at(size, 0), at(size, size), at(0, size))} style={{ fill: 'var(--ground)' }} />
      {drawn.map((b) => {
        const d = road([b.x + 0.7, b.y + 0.6], [3.4, 3.4])
        return (
          <g key={b.name}>
            <path d={d} fill="none" strokeWidth={7} strokeLinecap="round" style={{ stroke: mix('sand', 14), opacity: 0.55 }} />
            {b.state !== 'idle' && <Route d={d} tone={CHIP[b.state][1]} />}
          </g>
        )
      })}
      {house(far[0]!)}
      <Drum x={4} y={1.9} r={0.3} h={8} tone="sand" />
      <Drum x={4} y={1.9} r={0.15} h={82} z={8} tone="clay" />
      <Drum x={4} y={1.9} r={0.22} h={5} z={90} tone="sand" />
      {awake && <circle className="beacon" cx={tx} cy={ty} r={21} style={{ fill: SUN, opacity: 0.5 }} />}
      <circle cx={tx} cy={ty} r={9.5} style={{ fill: awake ? SUN : 'var(--win)', transition: 'fill .5s' }} />
      {house(far[1]!)}
      {house(far[2]!)}
      <Drum x={3.4} y={3.4} r={0.52} h={6} tone={awake ? 'rose' : 'sky'} />
      <g transform="translate(0 -6)">{paid > 0 && <Coins x={3.4} y={3.4} n={1 + paid * 2} r={0.3} />}</g>
      {house(far[3]!)}
      {drawn.map((b) => {
        // The nearest bank carries its label at its feet: above its roof it would hide the account everybody is paying.
        const near = b.x + b.y > 9
        const [cx, cy] = near ? at(b.x + 0.7, b.y + 0.6, -86) : at(b.x + 0.7, b.y + 0.6, 103)
        const [fill, line, ink] = CHIP[b.state]
        const [w, h] = [136, 44]
        const left = Math.max(-half - 22, Math.min(half + 22 - w, cx - w / 2))
        return (
          <g key={b.name} transform={`translate(${left} ${cy - h})`}>
            <path
              d={`M4 0H${w - 4}a4 4 0 0 1 4 4V${h - 4}a4 4 0 0 1 -4 4H${cx - left + 6}${near ? '' : 'l-6 7l-6 -7'}H4a4 4 0 0 1 -4 -4V4a4 4 0 0 1 4 -4z`}
              style={{ fill, stroke: line, strokeWidth: 1.3, transition: 'fill .5s, stroke .5s' }}
            />
            <text x={w / 2} y={18} textAnchor="middle" fontSize={13.5} fontWeight={650} style={{ fill: 'var(--ink)' }}>
              {b.amount ? `${b.name.replace(/ \(.*\)$/, '').slice(0, 15)}` : b.name.replace(/ \(.*\)$/, '')}
            </text>
            <text x={w / 2} y={34} textAnchor="middle" fontSize={12.5} fontWeight={600} style={{ fill: ink }}>
              {b.amount ?? b.status}
            </text>
          </g>
        )
      })}
    </svg>
  )
}
const cxTown = (c?: string) => `town ${c ?? ''}`

const CLOTHES = ['blue', 'clay', 'mint', 'sky', 'rose', 'green'] as const
/** A small figure beside a name. The colour comes from the id, so somebody keeps theirs; nothing about the person is guessed. */
export function Figure({ id, className }: { id: string; className?: string }) {
  const n = [...id].reduce((sum, c) => (sum * 31 + c.charCodeAt(0)) % 997, 7)
  return (
    <svg viewBox="-17 -56 34 64" className={className} aria-hidden="true">
      <Person x={0} y={0} tone={CLOTHES[n % CLOTHES.length]!} />
    </svg>
  )
}
