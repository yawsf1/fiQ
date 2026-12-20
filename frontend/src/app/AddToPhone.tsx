import { Smartphone } from 'lucide-react'
import { useState, type ComponentProps } from 'react'
import { useTranslation } from 'react-i18next'
import { Button, Dialog, Segmented } from '@/design/ui'
import { isApple, isInstalled, useInstall } from '@/lib/device'

type Phone = 'ANDROID' | 'IPHONE'
/** Asks the browser to install fiQ. A browser that cannot be asked gets the person four steps to follow instead. */
export function AddToPhone(p: Pick<ComponentProps<typeof Button>, 'variant' | 'size' | 'className'>) {
  const { t } = useTranslation()
  const install = useInstall()
  const [open, setOpen] = useState(false)
  const [phone, setPhone] = useState<Phone>(isApple ? 'IPHONE' : 'ANDROID')
  if (isInstalled()) return null
  return (
    <>
      <Button {...p} onClick={install ?? (() => setOpen(true))}>
        <Smartphone className="size-5" aria-hidden /> {t('shareHint.install')}
      </Button>
      <Dialog open={open} onClose={() => setOpen(false)} title={t('install.title')}>
        <Segmented<Phone>
          label={t('install.which')}
          value={phone}
          onChange={setPhone}
          options={[
            { value: 'ANDROID', label: 'Android' },
            { value: 'IPHONE', label: 'iPhone' },
          ]}
        />
        <ol className="mt-5 space-y-4">
          {[1, 2, 3, 4].map((n) => (
            <li key={n} className="flex items-start gap-3.5">
              <span className="grid size-7 shrink-0 place-items-center rounded-sm bg-accent-soft font-semibold tabular-nums">{n}</span>
              <span className="pt-0.5">{t(`install.${phone}.${n}`)}</span>
            </li>
          ))}
        </ol>
      </Dialog>
    </>
  )
}
