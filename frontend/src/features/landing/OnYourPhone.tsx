import { Smartphone } from 'lucide-react'
import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { encode } from 'uqr'
import { Button, Dialog } from '@/design/ui'
import { useBootstrap } from '@/lib/session'

/** Black on white in both themes, inside the four empty modules the standard asks for: cameras fail on less. */
function Code({ address, label }: { address: string; label: string }) {
  const { size, path } = useMemo(() => {
    const { data, size } = encode(address, { ecc: 'M', border: 4 })
    const path = data.flatMap((row, y) => row.flatMap((on, x) => (on ? [`M${x} ${y}h1v1h-1z`] : []))).join('')
    return { size, path }
  }, [address])
  return (
    <svg viewBox={`0 0 ${size} ${size}`} role="img" aria-label={label} shapeRendering="crispEdges" className="w-full">
      <rect width={size} height={size} fill="#fff" />
      <path d={path} fill="#000" />
    </svg>
  )
}

/** Shown only while this copy has a public address: a room of people can open it by pointing a camera at the screen. */
export function OnYourPhone() {
  const { t } = useTranslation()
  const { data } = useBootstrap()
  const [open, setOpen] = useState(false)
  if (!data?.link) return null
  const address = new URL(data.link).host
  return (
    <>
      <Button size="lg" className="max-sm:hidden" onClick={() => setOpen(true)}>
        <Smartphone className="size-5" aria-hidden /> {t('phone.open')}
      </Button>
      <Dialog open={open} onClose={() => setOpen(false)} title={t('phone.title')}>
        <p className="text-ink-2">{t('phone.detail')}</p>
        <div className="mx-auto my-4 max-w-96 border border-line">
          <Code address={data.link} label={t('phone.code', { address })} />
        </div>
        <p className="text-center text-[1.15rem] font-semibold [overflow-wrap:anywhere]">
          <bdi>{address}</bdi>
        </p>
        {address.includes('ngrok') && <p className="mt-3 text-center text-[0.92rem] text-ink-2">{t('phone.note')}</p>}
      </Dialog>
    </>
  )
}
