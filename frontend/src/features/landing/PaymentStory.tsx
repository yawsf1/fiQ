import { RotateCcw } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/design/ui'
import { NetworkScene, type BankState } from './NetworkScene'

const LAST = 5
const AMOUNTS = [1200, 800, 2500, 1500]
const state = (bank: number, step: number): BankState => {
  if (bank === 3) return step >= 5 ? 'held' : step >= 4 ? 'warned' : 'idle'
  return step >= 5 ? 'alerted' : step > bank ? 'paid' : 'idle'
}

/** The idea in fifteen seconds, with the rules of the real engine: three banks, three payers, then everyone else is asked to confirm. */
export function PaymentStory() {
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

  return (
    <div ref={root}>
      <NetworkScene
        banks={AMOUNTS.map((amount, i) => ({
          name: t('story.bank', { n: 'ABCD'[i] }),
          amount: state(i, step) === 'idle' ? undefined : amount,
          state: state(i, step),
        }))}
        mood={step >= 4 ? 'crow' : step >= 3 ? 'calm' : 'asleep'}
        caption={t(`story.step${step}`)}
        account="999 780 •••• 4821"
      />
      <div className="mt-3 flex min-h-10 items-center justify-between gap-x-4 gap-y-1 max-sm:min-h-20 max-sm:flex-col max-sm:items-start">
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
}
