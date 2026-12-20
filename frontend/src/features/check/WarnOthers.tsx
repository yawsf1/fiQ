import { Check, Copy, MessageCircle, Megaphone, Share2 } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button, ButtonAnchor, Dialog } from '@/design/ui'
import type { Analysis } from '@/lib/api'
import { useScamName } from './Verdict'

/** A ready warning to pass on. It never contains the message that was checked. */
export function WarnOthers({ analysis, size = 'lg' }: { analysis: Analysis; size?: 'md' | 'lg' }) {
  const { t } = useTranslation()
  const name = useScamName()(analysis)
  const [open, setOpen] = useState(false)
  const [copied, setCopied] = useState(false)
  const text = `${name ? t('warn.text', { what: name }) : t('warn.textPlain')}\n${t('warn.check')} ${location.origin}`
  return (
    <>
      <Button size={size} onClick={() => setOpen(true)}>
        <Megaphone className="size-5" /> {t('warn.open')}
      </Button>
      <Dialog open={open} onClose={() => setOpen(false)} title={t('warn.title')}>
        <p className="text-ink-2">{t('warn.detail')}</p>
        <blockquote className="my-5 whitespace-pre-wrap rounded-md border border-line bg-sunken p-4 [overflow-wrap:anywhere]">
          {text}
        </blockquote>
        <div className="actions">
          <ButtonAnchor variant="primary" href={`https://wa.me/?text=${encodeURIComponent(text)}`}>
            <MessageCircle className="size-5" aria-hidden /> WhatsApp
          </ButtonAnchor>
          {typeof navigator.share === 'function' && (
            <Button onClick={() => void navigator.share({ text }).catch(() => undefined)}>
              <Share2 className="size-5" /> {t('warn.other')}
            </Button>
          )}
          <Button
            variant="quiet"
            onClick={() =>
              void navigator.clipboard?.writeText(text).then(() => {
                setCopied(true)
                setTimeout(() => setCopied(false), 2000)
              })
            }
          >
            {copied ? <Check className="size-5" /> : <Copy className="size-5" />} {t(copied ? 'common.copied' : 'common.copy')}
          </Button>
        </div>
      </Dialog>
    </>
  )
}
