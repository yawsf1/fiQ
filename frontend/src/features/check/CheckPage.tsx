import { useMutation, useQueryClient } from '@tanstack/react-query'
import { ClipboardPaste, FileAudio, ImagePlus, Mic, X } from 'lucide-react'
import { useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate } from 'react-router'
import { cx } from '@/design/cx'
import { Button, Field, FormError, PageHead, Select, Textarea } from '@/design/ui'
import { api, ApiError, type Submitted } from '@/lib/api'
import { canPaste, type Shared } from '@/lib/device'
import { issue, limit } from '@/lib/forms'
import { useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'
import { USAGE } from '@/lib/usage'
import { AUDIO_BYTES, detect, IMAGE_BYTES, unfinished, type Typed } from './kinds'
import { Recent } from './Recent'
import { ShareHint } from './ShareHint'

const LIMITS: Record<Typed, number> = {
  TEXT: limit('TextRequest', 'content'),
  URL: limit('UrlRequest', 'content'),
  PHONE: limit('PhoneRequest', 'content'),
  RIB: limit('RibRequest', 'content'),
}
const MAX = Math.max(...Object.values(LIMITS))
type Media = { file: File; kind: 'IMAGE' | 'VOICE'; url: string }

/** One box for everything: typing, pasting or dropping. fiQ names what it recognised and lets the person correct it. */
export function CheckPage() {
  const { t } = useTranslation()
  const me = useMe()!
  useTitle(t('nav.check'))
  const navigate = useNavigate()
  const client = useQueryClient()
  const [shared] = useState((useLocation().state as { shared?: Shared } | null)?.shared)
  const [value, setValue] = useState(shared?.file ? '' : (shared?.text ?? ''))
  const [chosen, setChosen] = useState<Typed>()
  const [media, setMedia] = useState<Media>()
  const [problem, setProblem] = useState<string>()
  const [over, setOver] = useState(false)
  const image = useRef<HTMLInputElement>(null)
  const audio = useRef<HTMLInputElement>(null)
  const kind = chosen ?? detect(value)
  const max = LIMITS[kind]
  const hint = !media && kind === 'TEXT' && !chosen ? unfinished(value) : undefined
  // Same content, same key: a double click or a retry after a lost connection returns the first result.
  const key = useMemo(() => [value, media, crypto.randomUUID()] as const, [value, media])[2]

  const send = useMutation({
    meta: { inline: true },
    mutationFn: () => {
      const headers = { 'Idempotency-Key': key }
      if (media) {
        const form = new FormData()
        form.set('file', media.file)
        return api<Submitted>('POST', `/api/v1/submissions/media?kind=${media.kind}`, { form, headers })
      }
      return api<Submitted>('POST', `/api/v1/submissions/${kind.toLowerCase()}`, { body: { content: value }, headers })
    },
    onSuccess: (s) => {
      client.setQueryData(['submission', s.id], s)
      void client.invalidateQueries({ queryKey: ['submissions'] })
      void client.invalidateQueries({ queryKey: USAGE })
      navigate(`/results/${s.id}`)
    },
    onError: (e) => {
      if (e instanceof ApiError && e.code === 'QUOTA_EXCEEDED') void client.invalidateQueries({ queryKey: USAGE })
      const field = e instanceof ApiError ? e.fieldErrors[0] : undefined
      setProblem(
        field ? issue(field.messageKey, field.params) : e instanceof ApiError ? issue(e.messageKey, e.params) : issue('error.internal'),
      )
    },
  })

  function take(file: File | undefined) {
    if (!file) return
    const type = file.type.startsWith('image/')
      ? 'IMAGE'
      : file.type.startsWith('audio/') || /\.(ogg|opus|m4a|mp3|wav|webm)$/i.test(file.name)
        ? 'VOICE'
        : null
    if (!type) return setProblem(issue('error.unsupportedFile'))
    if (file.size > (type === 'IMAGE' ? IMAGE_BYTES : AUDIO_BYTES))
      return setProblem(issue('check.tooBig', { max: (type === 'IMAGE' ? IMAGE_BYTES : AUDIO_BYTES) / 1024 / 1024 }))
    setProblem(undefined)
    setMedia({ file, kind: type, url: URL.createObjectURL(file) })
  }
  // Shared from another app: it is checked at once, the person already said what they want.
  const [auto, setAuto] = useState(Boolean(shared))
  useEffect(() => {
    if (!shared) return
    history.replaceState({ ...history.state, usr: null }, '')
    take(shared.file)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [shared])
  useEffect(() => {
    if (!auto || (shared?.file && !media && !problem)) return
    setAuto(false)
    if (!problem && (media || value.trim()) && value.length <= max) send.mutate()
  }, [auto, shared, media, problem, value, max, send])
  const paste = () =>
    navigator.clipboard.readText().then(
      (v) => {
        setValue(v)
        setChosen(undefined)
        setProblem(undefined)
        setAuto(true)
      },
      () => setProblem(issue('paste.denied')),
    )
  useEffect(() => () => void (media && URL.revokeObjectURL(media.url)), [media])

  return (
    <>
      <PageHead scene="check" title={t('check.title', { name: me.user.name.split(' ')[0] })}>
        {t('check.lead')}
      </PageHead>
      <form
        noValidate
        onSubmit={(e) => {
          e.preventDefault()
          if (!media && !value.trim()) return setProblem(issue('validation.required'))
          if (!media && value.length > max) return setProblem(issue('validation.maxLength', { max }))
          send.mutate()
        }}
      >
        <div
          onDragOver={(e) => {
            e.preventDefault()
            setOver(true)
          }}
          onDragLeave={() => setOver(false)}
          onDrop={(e) => {
            e.preventDefault()
            setOver(false)
            take(e.dataTransfer.files[0])
          }}
          onPaste={(e) => {
            const file = e.clipboardData.files[0]
            if (file) {
              e.preventDefault()
              take(file)
            }
          }}
          className={cx('rounded-lg border bg-surface p-4 transition-colors sm:p-5', over ? 'border-accent bg-accent-soft' : 'border-line')}
        >
          {media ? (
            <div className="flex items-center gap-4">
              {media.kind === 'IMAGE' ? (
                <img src={media.url} alt={t('check.preview')} className="max-h-72 min-w-0 flex-1 rounded-md bg-sunken object-contain" />
              ) : (
                <div className="flex min-w-0 flex-1 items-center gap-3 rounded-md bg-sunken p-4">
                  <FileAudio className="size-7 shrink-0 text-accent" aria-hidden />
                  <bdi className="truncate">{media.file.name}</bdi>
                </div>
              )}
              <Button variant="quiet" size="sm" onClick={() => setMedia(undefined)}>
                <X className="size-4" /> {t('check.remove')}
              </Button>
            </div>
          ) : (
            <Field
              label={t('check.label')}
              hideLabel
              hint={hint && t(hint)}
              count={value.length > max * 0.8 ? { value: value.length, max } : undefined}
            >
              {(a) => (
                <Textarea
                  {...a}
                  autoFocus
                  value={value}
                  maxLength={MAX}
                  onChange={(e) => {
                    setValue(e.target.value)
                    setChosen(undefined)
                    setProblem(undefined)
                  }}
                  placeholder={t('check.placeholder')}
                  className="min-h-36 border-0 sm:min-h-44 px-1 text-[1.05rem] focus-visible:shadow-none"
                />
              )}
            </Field>
          )}
          <div className="mt-3 flex flex-wrap items-center gap-2 border-t border-line pt-3">
            {!value && !media && (
              <div className="flex gap-2 max-sm:grid max-sm:w-full max-sm:auto-cols-fr max-sm:grid-flow-col max-sm:[&>button]:h-auto max-sm:[&>button]:flex-col max-sm:[&>button]:gap-1.5 max-sm:[&>button]:border max-sm:[&>button]:border-line max-sm:[&>button]:px-1.5 max-sm:[&>button]:py-2.5 max-sm:[&>button]:leading-snug">
                {canPaste() && (
                  <Button variant="quiet" size="sm" onClick={() => void paste()}>
                    <ClipboardPaste className="size-5" /> {t('paste.open')}
                  </Button>
                )}
                <Button variant="quiet" size="sm" onClick={() => image.current?.click()}>
                  <ImagePlus className="size-5" /> {t('check.image')}
                </Button>
                <Button variant="quiet" size="sm" onClick={() => audio.current?.click()}>
                  <Mic className="size-5" /> {t('check.voice')}
                </Button>
              </div>
            )}
            {value.trim() && !media && (
              <div className="flex items-center gap-2 text-[0.92rem] text-ink-2">
                {t('check.as')}
                <Select<Typed>
                  label={t('check.as')}
                  value={kind}
                  onChange={setChosen}
                  className="w-auto min-h-9 py-1 text-ink"
                  options={(['TEXT', 'URL', 'PHONE', 'RIB'] as const).map((k) => ({ value: k, label: t(`kind.${k}`) }))}
                />
              </div>
            )}
            <Button type="submit" variant="primary" size="lg" loading={send.isPending} className="ms-auto max-sm:w-full">
              {t('check.submit')}
            </Button>
          </div>
          <input
            ref={image}
            type="file"
            accept="image/png,image/jpeg,image/webp"
            hidden
            onChange={(e) => {
              take(e.target.files?.[0])
              e.target.value = ''
            }}
          />
          <input
            ref={audio}
            type="file"
            accept="audio/*,.ogg,.opus,.m4a"
            hidden
            onChange={(e) => {
              take(e.target.files?.[0])
              e.target.value = ''
            }}
          />
        </div>
        {problem && (
          <div className="mt-4">
            <FormError message={problem} />
          </div>
        )}
        <p className="mt-3 text-[0.88rem] text-ink-2">{t(me.account?.profile.contribute ? 'check.privacyOn' : 'check.privacyOff')}</p>
      </form>
      <ShareHint />
      <Recent />
    </>
  )
}
