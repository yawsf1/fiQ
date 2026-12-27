import { RotateCcw } from 'lucide-react'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/design/ui'
import { BankScene, SceneCaption, type BankState } from './NetworkScene'

const LAST = 5
const AMOUNTS = [1200, 800, 2500, 1500]
const state = (bank: number, step: number): BankState => {
  if (bank === 3) return step >= 5 ? 'held' : step >= 4 ? 'warned' : 'idle'
  return step >= 5 ? 'alerted' : step > bank ? 'paid' : 'idle'
}

/** The idea in fifteen seconds, with the rules of the real engine: three banks, three payers, then everyone else is asked to confirm. */
function useStory() {
  const { t } = useTranslation()
  const [step, setStep] = useState(0)
  const [playing, setPlaying] = useState(false)
  const root = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (matchMedia('(prefers-reduced-motion: reduce)').matches || typeof IntersectionObserver === 'undefined') return setStep(LAST)
    const seen = new IntersectionObserver(
      ([e]) => {
        if (!e?.isIntersecting) return
        seen.disconnect()
        setPlaying(true)
      },
      { threshold: 0.35 },
    )
    if (root.current) seen.observe(root.current)
    return () => seen.disconnect()
  }, [])
  useEffect(() => {
    if (!playing) return
    if (step >= LAST) return setPlaying(false)
    const timer = setTimeout(() => setStep((s) => s + 1), step === 0 ? 900 : step < 3 ? 1500 : 3000)
    return () => clearTimeout(timer)
  }, [playing, step])

  const scene = (
    <div ref={root}>
      <BankScene
        className="max-w-[46rem]"
        banks={AMOUNTS.map((amount, i) => ({
          name: t('story.bank', { n: 'ABCD'[i] }),
          amount: state(i, step) === 'idle' ? undefined : amount,
          state: state(i, step),
        }))}
      />
    </div>
  )
  const told = (
    <div>
      <SceneCaption
        mood={step >= 4 ? 'crow' : step >= 3 ? 'calm' : 'asleep'}
        caption={t(`story.step${step}`)}
        account="999 780 •••• 4821"
      />
      <div className="mt-2 flex min-h-10 items-center justify-between gap-x-4 gap-y-1 max-sm:min-h-20 max-sm:flex-col max-sm:items-start">
        <p className="text-[0.84rem] text-ink-2">{t('story.note')}</p>
        {step === LAST && (
          <Button
            size="sm"
            variant="quiet"
            className="max-sm:-ms-3"
            onClick={() => {
              setStep(0)
              setPlaying(true)
            }}
          >
            <RotateCcw className="size-4" aria-hidden /> {t('story.again')}
          </Button>
        )}
      </div>
    </div>
  )
  return { scene, told }
}

export function PaymentStory() {
  const { scene, told } = useStory()
  return (
    <div className="space-y-3">
      {scene}
      {told}
    </div>
  )
}

/** The first screen: the introduction and the sentence in the middle, beside the drawing. On small screens the drawing comes between them. */
export function PaymentIntro({ children }: { children: ReactNode }) {
  const { scene, told } = useStory()
  return (
    <section className="iso-grid frame-pad grid content-center gap-x-12 gap-y-7 border-b border-line py-10 xl:min-h-[min(calc(100svh-4.1rem),66rem)] xl:grid-cols-[1fr_1.2fr] xl:py-6">
      <div className="xl:self-end">{children}</div>
      <div className="xl:col-start-2 xl:row-span-2 xl:row-start-1 xl:self-center">{scene}</div>
      <div className="xl:self-start">{told}</div>
    </section>
  )
}
