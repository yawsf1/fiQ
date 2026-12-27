import { useTranslation } from 'react-i18next'
import { Rooster } from '@/design/Rooster'
import { Scene } from '@/design/scenes'
import { ButtonLink, PageHead, Panel } from '@/design/ui'
import { useTitle } from '@/lib/title'
import { PaymentStory } from './PaymentStory'

const STEPS = [
  ['read', 'check'],
  ['rules', 'trace'],
  ['community', 'radar'],
  ['model', 'servers'],
  ['answer', 'aid'],
] as const
const KINDS = ['TEXT', 'URL', 'IMAGE', 'VOICE', 'PHONE', 'RIB'] as const

export function HowPage() {
  const { t } = useTranslation()
  useTitle(t('nav.how'))
  return (
    <>
      <h1 tabIndex={-1} className="text-[clamp(1.9rem,1.3rem+2.2vw,2.9rem)]">
        {t('how.title')}
      </h1>
      <p className="mt-4 max-w-3xl text-[1.08rem] text-ink-2">{t('how.lead')}</p>
      <ol className="mt-10 grid gap-px overflow-hidden rounded-lg border border-line bg-line sm:grid-cols-2 lg:grid-cols-3">
        {STEPS.map(([s, scene], i) => (
          <li key={s} className="bg-surface p-6 last:sm:max-lg:col-span-2">
            <div className="flex items-end justify-between">
              <span className="grid size-9 place-items-center self-start rounded-sm bg-accent-soft font-display font-bold text-accent">
                {i + 1}
              </span>
              <Scene name={scene} className="h-32" />
            </div>
            <div>
              <h2 className="mt-4 text-[1.1rem]">{t(`how.${s}`)}</h2>
              <p className="mt-1.5 text-ink-2">{t(`how.${s}Detail`)}</p>
            </div>
          </li>
        ))}
        <li className="flex items-center justify-center bg-surface p-6 max-lg:hidden" aria-hidden="true">
          <Rooster mood="crow" className="w-32" />
        </li>
      </ol>
      <div className="mt-5 grid items-start gap-5 xl:grid-cols-2">
        <Panel title={t('how.network')} detail={t('how.networkDetail')} className="xl:col-span-2">
          <PaymentStory />
        </Panel>
        <Panel title={t('how.kinds')} flush>
          <dl className="divide-y divide-line">
            {KINDS.map((k) => (
              <div key={k} className="grid gap-x-6 px-5 py-3 sm:grid-cols-[10rem_1fr]">
                <dt className="font-semibold">{t(`kind.${k}`)}</dt>
                <dd className="text-ink-2">{t(`how.kind.${k}`)}</dd>
              </div>
            ))}
          </dl>
        </Panel>
        <div className="space-y-5">
          <Panel title={t('how.campaign')}>
            <p className="text-ink-2">{t('how.campaignDetail')}</p>
          </Panel>
          <Panel title={t('how.limits')}>
            <ul className="list-disc space-y-2 ps-5">
              {[1, 2, 3, 5, 4].map((n) => (
                <li key={n}>{t(`how.limit${n}`)}</li>
              ))}
            </ul>
          </Panel>
        </div>
      </div>
      <ButtonLink to="/#check" variant="primary" size="lg" className="mt-8 self-start">
        {t('nav.check')}
      </ButtonLink>
    </>
  )
}
export function PrivacyPage() {
  const { t } = useTranslation()
  useTitle(t('footer.privacy'))
  return (
    <>
      <PageHead scene="lock" title={t('privacy.title')}>
        {t('privacy.lead')}
      </PageHead>
      <dl className="divide-y divide-line rounded-lg border border-line bg-surface">
        {['store', 'share', 'payments', 'family', 'model', 'links', 'delete', 'cookies', 'demo'].map((k) => (
          <div key={k} className="grid gap-x-10 gap-y-1 px-5 py-4 sm:grid-cols-[16rem_1fr] sm:px-6">
            <dt className="font-semibold">{t(`privacy.${k}`)}</dt>
            <dd className="text-ink-2">{t(`privacy.${k}Detail`)}</dd>
          </div>
        ))}
      </dl>
    </>
  )
}
