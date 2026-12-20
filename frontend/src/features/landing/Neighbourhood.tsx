import { Moon, MousePointerClick } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Medina, NEIGHBOURHOOD, type Wave } from '@/design/Medina'
import { Button } from '@/design/ui'

/** Same rule as the real engine: three people who do not know each other, then everyone is warned. */
const NEEDED = 3
const SCRIPT: [number, number][] = [
  [0, 2],
  [4, 5],
  [5, 1],
]

export function Neighbourhood() {
  const { t } = useTranslation()
  const [taps, setTaps] = useState<[number, number][]>([])
  const [manual, setManual] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  const awake = taps.length >= NEEDED
  const waves: Wave[] = taps.map(([x, y], i) => ({ x, y, reach: awake && i === taps.length - 1 ? 99 : 0.5 }))
  const add = (x: number, y: number) => setTaps((p) => (p.length >= NEEDED || p.some((q) => q[0] === x && q[1] === y) ? p : [...p, [x, y]]))

  // Demonstrates itself once when it scrolls into view, and stops for good at the first touch.
  useEffect(() => {
    if (manual || matchMedia('(prefers-reduced-motion: reduce)').matches || typeof IntersectionObserver === 'undefined') return
    const timers: ReturnType<typeof setTimeout>[] = []
    const seen = new IntersectionObserver(
      ([e]) => {
        if (!e?.isIntersecting) return
        seen.disconnect()
        SCRIPT.forEach(([x, y], i) => timers.push(setTimeout(() => add(x, y), 900 + i * 1300)))
      },
      { threshold: 0.45 },
    )
    if (root.current) seen.observe(root.current)
    return () => {
      seen.disconnect()
      timers.forEach(clearTimeout)
    }
  }, [manual])
  const tap = (x: number, y: number) => {
    if (!manual) {
      setManual(true)
      setTaps(awake ? [[x, y]] : (p) => [...p.filter((q) => q[0] !== x || q[1] !== y), [x, y]])
    } else if (awake) setTaps([[x, y]])
    else add(x, y)
  }
  return (
    <div ref={root}>
      <Medina
        size={6}
        buildings={NEIGHBOURHOOD}
        waves={waves}
        onTap={tap}
        title={t('landing.medina')}
        className="mx-auto w-full max-w-3xl touch-manipulation"
      />
      <div className="mx-auto mt-4 flex max-w-xl flex-col items-center gap-4 text-center">
        <p className="min-h-[3.4em] text-[1.1rem] font-medium" role="status">
          {t(`landing.wake${taps.length}`)}
        </p>
        {awake ? (
          <Button
            onClick={() => {
              setManual(true)
              setTaps([])
            }}
          >
            <Moon className="size-4" /> {t('landing.sleep')}
          </Button>
        ) : (
          <Button
            onClick={() => {
              const next = SCRIPT.find(([x, y]) => !taps.some((q) => q[0] === x && q[1] === y))
              if (next) tap(...next)
            }}
          >
            <MousePointerClick className="size-4" /> {t('landing.report')}
          </Button>
        )}
      </div>
    </div>
  )
}
