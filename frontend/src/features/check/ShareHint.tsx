import { Share } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { AddToPhone } from '@/app/AddToPhone'
import { isApple } from '@/lib/device'

/** The shortest way from a doubtful message to an answer: the share button people already use. */
export function ShareHint() {
  const { t } = useTranslation()
  return (
    <aside className="mt-6 flex flex-wrap items-start gap-x-4 sm:items-center sm:gap-x-5 gap-y-3 rounded-lg border border-line bg-surface px-5 py-4">
      <Share className="size-6 shrink-0 text-accent" aria-hidden />
      <div className="min-w-0 flex-1 basis-52">
        <p className="font-semibold leading-snug">{t('shareHint.title')}</p>
        <p className="mt-0.5 text-[0.94rem] text-ink-2">{t(isApple ? 'shareHint.apple' : 'shareHint.detail')}</p>
      </div>
      <AddToPhone className="max-sm:w-full" />
    </aside>
  )
}
