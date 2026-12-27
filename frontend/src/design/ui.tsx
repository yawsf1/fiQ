import { Check, ChevronDown, ChevronLeft, ChevronRight, CircleAlert, Copy, Loader2, X } from 'lucide-react'
import {
  Checkbox as RxCheckbox,
  Dialog as RxDialog,
  DropdownMenu as RxMenu,
  Select as RxSelect,
  Switch as RxSwitch,
  ToggleGroup,
  Tooltip as RxTooltip,
  RadioGroup,
} from 'radix-ui'
import { useEffect, useId, useState, type ComponentProps, type ReactNode, lazy, Suspense, type CSSProperties } from 'react'
import type { FieldError } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link, type LinkProps } from 'react-router'
import { ApiError } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { cx } from './cx'
import { Rooster, type Mood } from './Rooster'
import { TINTS, type World } from './tints'

/** The drawings are a file of their own: a page is readable before they arrive, and its height does not change when they do. */
const Scene = lazy(() => import('./scenes').then((m) => ({ default: m.Scene })))

const dir = () => document.documentElement.dir as 'ltr' | 'rtl'

// ---- actions ----------------------------------------------------------------------------------------------------------

type Variant = 'primary' | 'secondary' | 'quiet' | 'danger'
type Size = 'sm' | 'md' | 'lg'
/** One primary per view: it is the main button. Everything else is secondary or quiet. */
const button = (variant: Variant, size: Size, extra?: string) =>
  cx(
    'inline-flex shrink-0 select-none items-center justify-center gap-2 rounded-md text-center font-semibold transition-[background,border-color,color] duration-150 disabled:opacity-55',
    { sm: 'min-h-9 px-3 text-[0.88rem]', md: 'min-h-10.5 px-4 text-[0.94rem]', lg: 'min-h-12 px-6 text-[1rem]' }[size],
    {
      primary: 'border border-transparent bg-accent text-on-accent hover:bg-accent-strong',
      secondary: 'border border-ink-2/35 bg-surface text-ink hover:border-ink-2 hover:bg-sunken',
      quiet: 'text-ink-2 hover:bg-muted-soft hover:text-ink',
      danger: 'border border-danger text-danger hover:bg-danger-soft',
    }[variant],
    extra,
  )

export function Button({
  variant = 'secondary',
  size = 'md',
  loading,
  className,
  children,
  disabled,
  type = 'button',
  ...p
}: ComponentProps<'button'> & { variant?: Variant; size?: Size; loading?: boolean }) {
  return (
    <button type={type} className={button(variant, size, className)} disabled={disabled || loading} aria-busy={loading || undefined} {...p}>
      {loading && <Loader2 className="size-[1.1em] animate-spin" aria-hidden />}
      {children}
    </button>
  )
}
export function ButtonLink({ variant = 'secondary', size = 'md', className, ...p }: LinkProps & { variant?: Variant; size?: Size }) {
  return <Link className={button(variant, size, className as string)} {...p} />
}
/** The same button for an address outside the app. */
export function ButtonAnchor({
  variant = 'secondary',
  size = 'md',
  className,
  ...p
}: ComponentProps<'a'> & { variant?: Variant; size?: Size }) {
  return <a target="_blank" rel="noreferrer" className={button(variant, size, className)} {...p} />
}
export function IconButton({ label, className, children, ...p }: ComponentProps<'button'> & { label: string }) {
  return (
    <Tooltip label={label}>
      <button
        type="button"
        aria-label={label}
        className={cx(
          'inline-grid size-10 shrink-0 place-items-center rounded-md text-ink-2 transition-colors hover:bg-muted-soft hover:text-ink disabled:opacity-50',
          className,
        )}
        {...p}
      >
        {children}
      </button>
    </Tooltip>
  )
}
export const TextLink = ({ className, ...p }: LinkProps) => <Link className={cx('link self-start', className as string)} {...p} />

export function Tooltip({ label, children }: { label: string; children: ReactNode }) {
  return (
    <RxTooltip.Root delayDuration={350}>
      <RxTooltip.Trigger asChild>{children}</RxTooltip.Trigger>
      <RxTooltip.Portal>
        <RxTooltip.Content
          sideOffset={6}
          className="z-(--z-toast) max-w-64 rounded-sm bg-ink px-2.5 py-1.5 text-[0.82rem] leading-snug text-bg shadow-2"
        >
          {label}
        </RxTooltip.Content>
      </RxTooltip.Portal>
    </RxTooltip.Root>
  )
}

// ---- messages ---------------------------------------------------------------------------------------------------------

/** Accepts anything that can go wrong and says it in the reader's language. */
export function useErrorText() {
  const { t } = useTranslation()
  const f = useFormat()
  /** Limits say how long, because "later" is not an answer. */
  const said = (key: string, params: Record<string, unknown> | undefined, otherwise: string): string => {
    const wait = Number(params?.retryAfter)
    if (key === 'error.rateLimited' && wait > 0)
      return wait < 90 ? t('limit.seconds', { count: Math.ceil(wait) }) : t('limit.minutes', { count: Math.ceil(wait / 60) })
    if (key === 'error.quotaExceeded' && wait > 0)
      return t('limit.checks', { n: f.number(Number(params?.limit)), time: f.dateTime(new Date(Date.now() + wait * 1000).toISOString()) })
    return t(key, { ...params, defaultValue: otherwise })
  }
  return (error: unknown): string => {
    if (error instanceof ApiError) return said(error.messageKey, error.params, t('error.internal'))
    if (typeof error === 'string') {
      try {
        const { key, params } = JSON.parse(error)
        return said(key, params, t('validation.invalid'))
      } catch {
        return t('validation.invalid')
      }
    }
    return t('error.internal')
  }
}
/** Counts a "wait n seconds" message down to nothing, so the person sees when to try again. */
function useCountdown(message: string | undefined) {
  const [now, setNow] = useState({ message, gone: 0 })
  const gone = now.message === message ? now.gone : 0
  let wait = 0
  try {
    const m = message ? JSON.parse(message) : undefined
    if (m?.key === 'error.rateLimited') wait = Number(m.params?.retryAfter) || 0
  } catch {
    /* not one of ours: shown as it is */
  }
  useEffect(() => {
    if (!wait) return
    const start = Date.now()
    const timer = setInterval(() => {
      const passed = Math.floor((Date.now() - start) / 1000)
      setNow({ message, gone: passed })
      if (passed >= wait) clearInterval(timer)
    }, 1000)
    return () => clearInterval(timer)
  }, [message, wait])
  if (!wait) return message
  return gone >= wait ? undefined : JSON.stringify({ key: 'error.rateLimited', params: { retryAfter: wait - gone } })
}
export function FormError({ message: given }: { message?: string }) {
  const text = useErrorText()
  const message = useCountdown(given)
  if (!message) return null
  return (
    <p role="alert" className="flex items-start gap-2.5 rounded-md bg-danger-soft px-4 py-3 text-[0.95rem] font-medium text-danger">
      <CircleAlert className="mt-0.5 size-5 shrink-0" aria-hidden />
      {text(message)}
    </p>
  )
}
export function Note({ tone = 'info', children, className }: { tone?: 'info' | 'warn' | 'safe'; children: ReactNode; className?: string }) {
  return (
    <div
      className={cx(
        'rounded-md border-s-3 px-4 py-3 text-[0.94rem]',
        { info: 'border-accent bg-accent-soft', warn: 'border-warn bg-warn-soft', safe: 'border-safe bg-safe-soft' }[tone],
        className,
      )}
    >
      {children}
    </div>
  )
}
export function EmptyState({
  mood = 'asleep',
  title,
  children,
  action,
  as: Heading = 'h2',
  bare,
  scene,
}: {
  mood?: Mood
  scene?: World
  title: string
  /** 'h1' when the state is the whole page. */
  as?: 'h1' | 'h2'
  children?: ReactNode
  action?: ReactNode
  /** Inside a panel that already draws the box. */
  bare?: boolean
}) {
  return (
    <div className={cx('flex flex-wrap items-center gap-x-7 gap-y-4 p-5 sm:p-7', !bare && 'rounded-lg border border-line bg-surface')}>
      {scene ? (
        <div className="h-44 shrink-0">
          <Suspense>
            <Scene name={scene} className="h-full w-auto" />
          </Suspense>
        </div>
      ) : (
        <Rooster mood={mood} className="w-24 shrink-0" />
      )}
      <div className="min-w-0 flex-1 basis-64">
        <Heading>{title}</Heading>
        {children && <div className="mt-1.5 max-w-2xl text-ink-2">{children}</div>}
        {action && <div className="mt-4">{action}</div>}
      </div>
    </div>
  )
}
export function ErrorState({ error, retry }: { error: unknown; retry?: () => void }) {
  const { t } = useTranslation()
  const text = useErrorText()
  const trace = error instanceof ApiError && error.status >= 500 ? error.traceId : undefined
  return (
    <div role="alert">
      <EmptyState mood="calm" title={text(error)} action={retry && <Button onClick={retry}>{t('common.retry')}</Button>}>
        {trace && <span className="ltr-data text-[0.8rem]">{t('common.reference', { id: trace.slice(0, 8) })}</span>}
      </EmptyState>
    </div>
  )
}
export function PageLoading() {
  const { t } = useTranslation()
  return (
    <div role="status" aria-label={t('common.loading')} className="w-full space-y-4 in-[.flush]:p-5">
      <div className="skeleton h-9 w-2/5" />
      <div className="skeleton h-40 w-full" />
      <div className="skeleton h-24 w-full" />
    </div>
  )
}
/** Loading, failure and data for one query, in the same order on every page. */
export function Loaded<T>({
  query,
  children,
  loading,
}: {
  query: { data?: T; error: unknown; isPending: boolean; refetch: () => unknown }
  children: (data: T) => ReactNode
  loading?: ReactNode
}) {
  if (query.data !== undefined) return <>{children(query.data)}</>
  if (query.error) return <ErrorState error={query.error} retry={() => query.refetch()} />
  return <>{loading ?? <PageLoading />}</>
}

// ---- fields -----------------------------------------------------------------------------------------------------------

interface FieldProps {
  label: string
  hint?: ReactNode
  error?: FieldError
  count?: { value: number; max: number }
  hideLabel?: boolean
  children: (a11y: { id: string; 'aria-invalid'?: true; 'aria-describedby'?: string }) => ReactNode
}
export function Field({ label, hint, error, count, hideLabel, children }: FieldProps) {
  const id = useId()
  const text = useErrorText()
  const described = error || hint || count ? `${id}-d` : undefined
  return (
    <div className="space-y-1.5">
      <label htmlFor={id} className={cx('block text-[0.92rem] font-semibold', hideLabel && 'sr-only')}>
        {label}
      </label>
      {children({ id, 'aria-invalid': error ? true : undefined, 'aria-describedby': described })}
      {described && (
        <div id={described} className="flex items-start justify-between gap-4 text-[0.86rem] leading-snug">
          {error ? (
            <span role="alert" className="font-medium text-danger">
              {text(error.message)}
            </span>
          ) : (
            <span className="text-ink-2">{hint}</span>
          )}
          {count && (
            <span className={cx('ltr-data shrink-0 tabular-nums', count.value >= count.max ? 'font-semibold text-danger' : 'text-ink-2')}>
              {count.value}/{count.max}
            </span>
          )}
        </div>
      )}
    </div>
  )
}
export const Input = ({ className, ...p }: ComponentProps<'input'>) => <input className={cx('field min-h-10.5', className)} {...p} />
export const Textarea = ({ className, ...p }: ComponentProps<'textarea'>) => (
  <textarea className={cx('field field-sizing-content max-h-80 min-h-28 resize-none', className)} dir="auto" {...p} />
)

export function Select<V extends string>({
  value,
  onChange,
  options,
  label,
  placeholder,
  className,
  id,
  ...p
}: {
  value: V | undefined
  onChange: (v: V) => void
  options: { value: V; label: string }[]
  label?: string
  placeholder?: string
  className?: string
  id?: string
}) {
  return (
    <RxSelect.Root value={value ?? ''} onValueChange={(v) => v && onChange(v as V)} dir={dir()}>
      <RxSelect.Trigger
        id={id}
        aria-label={label}
        className={cx('field flex min-h-10.5 items-center justify-between gap-2 text-start data-[placeholder]:text-ink-2', className)}
        {...p}
      >
        <RxSelect.Value placeholder={placeholder} />
        <ChevronDown className="size-4 shrink-0 text-ink-2" aria-hidden />
      </RxSelect.Trigger>
      <RxSelect.Portal>
        <RxSelect.Content
          position="popper"
          sideOffset={6}
          className="z-(--z-toast) max-h-72 min-w-(--radix-select-trigger-width) overflow-hidden rounded-md border border-line bg-surface p-1.5 shadow-3 animate-[pop_.14s_var(--ease-out)]"
        >
          <RxSelect.Viewport>
            {options.map((o) => (
              <RxSelect.Item
                key={o.value}
                value={o.value}
                className="flex min-h-10 cursor-pointer select-none items-center justify-between gap-6 rounded-sm px-3 outline-none data-[highlighted]:bg-accent-soft data-[state=checked]:font-semibold"
              >
                <RxSelect.ItemText>{o.label}</RxSelect.ItemText>
                <RxSelect.ItemIndicator>
                  <Check className="size-4 text-accent" />
                </RxSelect.ItemIndicator>
              </RxSelect.Item>
            ))}
          </RxSelect.Viewport>
        </RxSelect.Content>
      </RxSelect.Portal>
    </RxSelect.Root>
  )
}
export function Segmented<V extends string>({
  value,
  onChange,
  options,
  label,
}: {
  value: V
  onChange: (v: V) => void
  options: { value: V; label: string }[]
  label: string
}) {
  return (
    <ToggleGroup.Root
      type="single"
      value={value}
      onValueChange={(v) => v && onChange(v as V)}
      aria-label={label}
      dir={dir()}
      className="inline-flex max-w-full rounded-md border border-line bg-sunken p-0.75 max-sm:flex max-sm:flex-wrap max-sm:[&>*]:grow"
    >
      {options.map((o) => (
        <ToggleGroup.Item
          key={o.value}
          value={o.value}
          className="min-h-9 whitespace-nowrap rounded-sm px-3 text-[0.9rem] sm:px-3.5 font-medium text-ink-2 transition-colors hover:text-ink data-[state=on]:bg-surface data-[state=on]:font-semibold data-[state=on]:text-ink data-[state=on]:shadow-1"
        >
          {o.label}
        </ToggleGroup.Item>
      ))}
    </ToggleGroup.Root>
  )
}
/** Big tappable answers, for questions where a dropdown would hide the choices. */
export function Choices<V extends string>({
  value,
  onChange,
  options,
  label,
  columns = 1,
}: {
  value: V | undefined
  onChange: (v: V) => void
  options: { value: V; title: string; detail?: string; icon?: ReactNode }[]
  label: string
  columns?: 1 | 2
}) {
  return (
    <RadioGroup.Root
      value={value ?? ''}
      onValueChange={(v) => onChange(v as V)}
      aria-label={label}
      dir={dir()}
      className={cx('grid gap-2.5', columns === 2 && 'sm:grid-cols-2')}
    >
      {options.map((o) => (
        <RadioGroup.Item
          key={o.value}
          value={o.value}
          className="group flex items-center gap-3.5 rounded-md border border-line bg-surface px-4 py-3 text-start transition-colors hover:border-ink-2 data-[state=checked]:border-accent data-[state=checked]:bg-accent-soft"
        >
          {o.icon ?? (
            <span
              className="grid size-5 shrink-0 place-items-center rounded-full border-2 border-ink-2 group-data-[state=checked]:border-accent"
              aria-hidden
            >
              <span className="size-2.5 rounded-full bg-accent opacity-0 group-data-[state=checked]:opacity-100" />
            </span>
          )}
          <span>
            <span className="block font-semibold leading-snug">{o.title}</span>
            {o.detail && <span className="block text-[0.9rem] leading-snug text-ink-2">{o.detail}</span>}
          </span>
        </RadioGroup.Item>
      ))}
    </RadioGroup.Root>
  )
}
export function Switch({
  checked,
  onChange,
  label,
  detail,
  disabled,
}: {
  checked: boolean
  onChange: (v: boolean) => void
  label: string
  detail?: string
  disabled?: boolean
}) {
  const id = useId()
  return (
    <div className="flex items-center justify-between gap-5">
      <label htmlFor={id} className="cursor-pointer">
        <span className="block font-medium leading-snug">{label}</span>
        {detail && <span className="block text-[0.9rem] leading-snug text-ink-2">{detail}</span>}
      </label>
      <RxSwitch.Root
        id={id}
        checked={checked}
        onCheckedChange={onChange}
        disabled={disabled}
        className="relative h-6.5 w-12 shrink-0 rounded-md bg-ink-2 transition-colors data-[state=checked]:bg-accent disabled:opacity-50"
      >
        <RxSwitch.Thumb className="block size-4.5 translate-x-1 rounded-sm bg-surface transition-transform duration-200 data-[state=checked]:translate-x-6.5 rtl:-translate-x-1 rtl:data-[state=checked]:-translate-x-6.5" />
      </RxSwitch.Root>
    </div>
  )
}
export function Checkbox({
  checked,
  onChange,
  children,
  className,
}: {
  checked: boolean
  onChange: (v: boolean) => void
  children: ReactNode
  className?: string
}) {
  const id = useId()
  return (
    <div className={cx('flex items-start gap-3', className)}>
      <RxCheckbox.Root
        id={id}
        checked={checked}
        onCheckedChange={(v) => onChange(v === true)}
        className="mt-0.5 grid size-6 shrink-0 place-items-center rounded-sm border-2 border-ink-2 bg-surface transition-colors data-[state=checked]:border-accent data-[state=checked]:bg-accent"
      >
        <RxCheckbox.Indicator>
          <Check className="size-4 text-on-accent" strokeWidth={3.5} />
        </RxCheckbox.Indicator>
      </RxCheckbox.Root>
      <label htmlFor={id} className="min-w-0 cursor-pointer">
        {children}
      </label>
    </div>
  )
}

// ---- surfaces ---------------------------------------------------------------------------------------------------------

export const Card = ({ className, ...p }: ComponentProps<'section'>) => (
  <section className={cx('min-w-0 rounded-lg border border-line bg-surface p-5 sm:p-6', className)} {...p} />
)
/** A titled box. `flush` lets a list or table run edge to edge. */
export function Panel({
  title,
  detail,
  action,
  flush,
  className,
  children,
  id,
}: {
  title: ReactNode
  detail?: ReactNode
  action?: ReactNode
  flush?: boolean
  className?: string
  children: ReactNode
  id?: string
}) {
  return (
    <section id={id} className={cx('flex min-w-0 flex-col rounded-lg border border-line bg-surface', className)}>
      <header className="flex flex-wrap items-center justify-between gap-x-5 gap-y-2.5 border-b border-line px-5 py-3.5">
        <div className="min-w-0">
          <h2 className="text-[1.02rem]">{title}</h2>
          {detail && <p className="mt-1 text-[0.9rem] leading-snug text-ink-2">{detail}</p>}
        </div>
        {action}
      </header>
      <div className={cx('min-w-0 flex-1', flush ? 'flush' : 'p-5')}>{children}</div>
    </section>
  )
}
/** One figure with its label; a row of them opens a dashboard. */
export function Stat({
  label,
  value,
  detail,
  tone,
  children,
}: {
  label: string
  value: ReactNode
  detail?: ReactNode
  tone?: 'danger' | 'safe'
  children?: ReactNode
}) {
  return (
    <div className="min-w-0 rounded-lg border border-line bg-surface px-5 py-4">
      <p className="text-[0.88rem] text-ink-2">{label}</p>
      <p
        className={cx(
          'mt-1 font-display text-[1.6rem] font-semibold leading-tight tabular-nums',
          tone && { danger: 'text-danger', safe: 'text-safe' }[tone],
        )}
      >
        {value}
      </p>
      {detail && <p className="mt-0.5 text-[0.86rem] text-ink-2">{detail}</p>}
      {children}
    </div>
  )
}
/** Opens every page: what it is for, what can be done, and a drawing of the subject itself. */
export function PageHead({
  title,
  children,
  action,
  scene,
  above,
}: {
  title: string
  children?: ReactNode
  action?: ReactNode
  scene?: World
  /** Labels that belong to the title, such as a status. */
  above?: ReactNode
}) {
  if (!scene)
    return (
      <header className="mb-6 flex flex-wrap items-end justify-between gap-x-6 gap-y-4">
        <div className={cx('min-w-0 max-w-3xl', !!action && 'grow basis-80')}>
          <h1 tabIndex={-1}>{title}</h1>
          {children && <p className="mt-1.5 text-ink-2">{children}</p>}
        </div>
        {action}
      </header>
    )
  return (
    <header
      className="page-head mb-6 grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 overflow-hidden rounded-lg border border-line px-5 sm:gap-x-8 sm:ps-8"
      style={{ '--tint': `var(--h-${TINTS[scene]})` } as CSSProperties}
    >
      <div className="min-w-0 max-w-2xl py-6 sm:py-8">
        {above && <div className="mb-3 flex flex-wrap items-center gap-2">{above}</div>}
        <h1 tabIndex={-1} className="text-[clamp(1.5rem,1.15rem+1.5vw,2.15rem)]">
          <bdi>{title}</bdi>
        </h1>
        {children && <p className="mt-2 text-[1.02rem] text-ink-2">{children}</p>}
        {action && <div className="mt-5 max-sm:hidden">{action}</div>}
      </div>
      <div className="h-24 self-end sm:h-48">
        <Suspense>
          <Scene name={scene} className="h-full w-auto max-w-[42vw]" />
        </Suspense>
      </div>
      {action && <div className="col-span-2 pb-5 sm:hidden [&_a]:w-full [&_button]:w-full">{action}</div>}
    </header>
  )
}
type Tone = 'neutral' | 'accent' | 'safe' | 'warn' | 'danger'
export function Badge({ tone = 'neutral', children, className }: { tone?: Tone; children: ReactNode; className?: string }) {
  return (
    <span
      className={cx(
        'inline-flex items-center gap-1.5 whitespace-nowrap rounded-sm px-2 text-[0.8rem] font-semibold leading-6',
        {
          neutral: 'bg-muted-soft text-ink',
          accent: 'bg-accent-soft text-ink',
          safe: 'bg-safe-soft text-safe',
          warn: 'bg-warn-soft text-warn',
          danger: 'bg-danger-soft text-danger',
        }[tone],
        className,
      )}
    >
      {children}
    </span>
  )
}
export function DemoTag() {
  const { t } = useTranslation()
  return (
    <Tooltip label={t('demo.detail')}>
      <span
        tabIndex={0}
        className="inline-flex whitespace-nowrap rounded-sm border border-dashed border-ink-2 px-1.5 text-[0.76rem] font-semibold leading-5 text-ink-2"
      >
        {t('demo.tag')}
      </span>
    </Tooltip>
  )
}

export function Dialog({
  open,
  onClose,
  title,
  children,
  wide,
}: {
  open: boolean
  onClose: () => void
  title: string
  children: ReactNode
  wide?: boolean
}) {
  const { t } = useTranslation()
  return (
    <RxDialog.Root open={open} onOpenChange={(v) => !v && onClose()}>
      <RxDialog.Portal>
        <RxDialog.Overlay className="fixed inset-0 z-(--z-overlay) bg-scrim animate-[pop_.16s]" />
        {/* A sheet on phones, a centred dialog from tablets up. */}
        <RxDialog.Content
          aria-describedby={undefined}
          className={cx(
            'fixed inset-x-0 bottom-0 z-(--z-overlay) max-h-[92dvh] overflow-y-auto rounded-t-xl bg-surface p-5 pb-[max(1.25rem,env(safe-area-inset-bottom))] shadow-3 animate-[sheet_.28s_var(--ease-out)] sm:inset-0 sm:m-auto sm:h-fit sm:rounded-lg sm:p-7 sm:animate-[pop_.18s_var(--ease-out)]',
            wide ? 'sm:max-w-2xl' : 'sm:max-w-lg',
          )}
        >
          <div className="mb-4 flex items-start justify-between gap-4">
            <RxDialog.Title className="text-[1.35rem]">{title}</RxDialog.Title>
            <RxDialog.Close
              className="-m-2 grid size-11 shrink-0 place-items-center rounded-md text-ink-2 hover:bg-muted-soft hover:text-ink"
              aria-label={t('common.close')}
            >
              <X className="size-5" />
            </RxDialog.Close>
          </div>
          {children}
        </RxDialog.Content>
      </RxDialog.Portal>
    </RxDialog.Root>
  )
}
/** Every destructive action passes through here. */
export function Confirm({
  trigger,
  title,
  children,
  action,
  onConfirm,
}: {
  trigger: (open: () => void) => ReactNode
  title: string
  children?: ReactNode
  action: string
  onConfirm: () => Promise<unknown>
}) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  return (
    <>
      {trigger(() => setOpen(true))}
      <Dialog open={open} onClose={() => setOpen(false)} title={title}>
        <div className="text-ink-2">{children}</div>
        <div className="mt-6 flex flex-wrap justify-end gap-3">
          <Button onClick={() => setOpen(false)}>{t('common.cancel')}</Button>
          <Button
            variant="danger"
            loading={busy}
            onClick={() => {
              setBusy(true)
              onConfirm()
                .then(() => setOpen(false))
                .catch(() => undefined)
                .finally(() => setBusy(false))
            }}
          >
            {action}
          </Button>
        </div>
      </Dialog>
    </>
  )
}

export function Menu({ trigger, children, align = 'end' }: { trigger: ReactNode; children: ReactNode; align?: 'start' | 'end' }) {
  return (
    <RxMenu.Root dir={dir()} modal={false}>
      <RxMenu.Trigger asChild>{trigger}</RxMenu.Trigger>
      <RxMenu.Portal>
        <RxMenu.Content
          align={align}
          sideOffset={8}
          collisionPadding={12}
          className="z-(--z-toast) max-h-(--radix-dropdown-menu-content-available-height) min-w-56 overflow-y-auto rounded-md border border-line bg-surface p-1.5 shadow-3 animate-[pop_.14s_var(--ease-out)]"
        >
          {children}
        </RxMenu.Content>
      </RxMenu.Portal>
    </RxMenu.Root>
  )
}
export const MenuItem = ({ className, ...p }: ComponentProps<typeof RxMenu.Item>) => (
  <RxMenu.Item
    className={cx(
      'flex min-h-10 cursor-pointer select-none items-center gap-3 rounded-sm px-3 outline-none data-[highlighted]:bg-accent-soft',
      className,
    )}
    {...p}
  />
)
export const MenuLabel = ({ children }: { children: ReactNode }) => (
  <RxMenu.Label className="px-3 pb-1 pt-2 text-[0.82rem] font-semibold text-ink-2">{children}</RxMenu.Label>
)
export const MenuLine = () => <RxMenu.Separator className="my-1.5 h-px bg-line" />

// ---- data -------------------------------------------------------------------------------------------------------------

export interface Column<T> {
  key: string
  head: string
  cell: (row: T) => ReactNode
  /** The column that titles the card on phones. */
  main?: boolean
  end?: boolean
}
/** A table from tablets up; on phones each row becomes a labelled card, so nothing scrolls sideways. */
export function Table<T>({ rows, columns, id, caption }: { rows: T[]; columns: Column<T>[]; id: (row: T) => string; caption: string }) {
  return (
    <table className="block w-full md:table">
      <caption className="sr-only">{caption}</caption>
      <thead className="hidden md:table-header-group">
        <tr>
          {columns.map((c) => (
            <th
              key={c.key}
              scope="col"
              className={cx(
                'border-b border-line bg-sunken/60 px-3 py-2.5 text-[0.84rem] font-semibold text-ink-2 first:ps-5 last:pe-5',
                c.end ? 'text-end' : 'text-start',
              )}
            >
              {c.head}
            </th>
          ))}
        </tr>
      </thead>
      <tbody className="block md:table-row-group">
        {rows.map((r) => (
          <tr
            key={id(r)}
            className="block border-b border-line px-5 py-3.5 transition-colors last:border-0 hover:bg-sunken/50 md:table-row md:py-0"
          >
            {columns.map((c) => (
              <td
                key={c.key}
                className={cx(
                  'flex items-baseline justify-between gap-4 py-1 md:table-cell md:px-3 md:py-3 md:align-middle md:first:ps-5 md:last:pe-5',
                  c.main && 'pb-1.5 font-semibold md:font-normal',
                  c.end && 'md:text-end',
                )}
              >
                {!c.main && c.head && <span className="text-[0.86rem] text-ink-2 md:hidden">{c.head}</span>}
                <span className="min-w-0 [overflow-wrap:anywhere]">{c.cell(r)}</span>
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  )
}
export function Pagination({ page, size, total, onChange }: { page: number; size: number; total: number; onChange: (p: number) => void }) {
  const { t } = useTranslation()
  const pages = Math.ceil(total / size)
  if (pages < 2) return null
  return (
    <nav className="flex items-center justify-end gap-2 border-t border-line px-4 py-2.5" aria-label={t('common.pages')}>
      <IconButton label={t('common.previous')} disabled={page === 0} onClick={() => onChange(page - 1)}>
        <ChevronLeft className="size-5 rtl:-scale-x-100" />
      </IconButton>
      <span className="text-[0.94rem] tabular-nums text-ink-2">{t('common.pageOf', { page: page + 1, pages })}</span>
      <IconButton label={t('common.next')} disabled={page + 1 >= pages} onClick={() => onChange(page + 1)}>
        <ChevronRight className="size-5 rtl:-scale-x-100" />
      </IconButton>
    </nav>
  )
}
/** Requests and answers of the API. Lines wrap on a phone, where half a line would be out of sight. */
export const Code = ({ className, ...p }: ComponentProps<'pre'>) => (
  <pre
    tabIndex={0}
    className={cx(
      'ltr-data overflow-x-auto rounded-md bg-band p-4 text-[0.82rem] leading-relaxed text-on-band max-sm:p-3.5 max-sm:text-[0.74rem] max-sm:whitespace-pre-wrap max-sm:[overflow-wrap:anywhere]',
      className,
    )}
    {...p}
  />
)
export function CopyField({ value, label }: { value: string; label: string }) {
  const { t } = useTranslation()
  const [done, setDone] = useState(false)
  return (
    <div className="flex items-stretch gap-2">
      <code
        aria-label={label}
        tabIndex={0}
        className="ltr-data min-w-0 flex-1 overflow-x-auto whitespace-nowrap max-sm:whitespace-normal max-sm:[overflow-wrap:anywhere] rounded-md bg-sunken px-3.5 py-2.5 text-[0.88rem]"
      >
        {value}
      </code>
      <Button
        onClick={() =>
          navigator.clipboard.writeText(value).then(() => {
            setDone(true)
            setTimeout(() => setDone(false), 1800)
          })
        }
      >
        {done ? <Check className="size-4" /> : <Copy className="size-4" />}
        {done ? t('common.copied') : t('common.copy')}
      </Button>
    </div>
  )
}
export function Meter({ value, label, tone = 'accent' }: { value: number; label: string; tone?: 'accent' | 'danger' | 'warn' | 'safe' }) {
  return (
    <div
      role="meter"
      aria-label={label}
      aria-valuenow={Math.round(value * 100)}
      aria-valuemin={0}
      aria-valuemax={100}
      className="h-2 overflow-hidden rounded-sm bg-sunken"
    >
      <div
        className={cx(
          'h-full rounded-sm transition-[width] duration-500',
          { accent: 'bg-accent', danger: 'bg-danger', warn: 'bg-saffron', safe: 'bg-safe' }[tone],
        )}
        style={{ width: `${Math.min(100, Math.max(0, value * 100))}%` }}
      />
    </div>
  )
}
