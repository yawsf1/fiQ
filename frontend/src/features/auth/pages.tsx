import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Check, CircleAlert, Eye, EyeOff, KeyRound } from 'lucide-react'
import { useEffect, useRef, useState, type ComponentProps, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate, useSearchParams } from 'react-router'
import { z } from 'zod'
import { constraints } from '@/contracts/constraints'
import { Medina, NEIGHBOURHOOD } from '@/design/Medina'
import { Rooster } from '@/design/Rooster'
import { Button, ButtonLink, Field, FormError, Input, Note, TextLink } from '@/design/ui'
import { api, ApiError } from '@/lib/api'
import { issue, limit, text, useApiForm } from '@/lib/forms'
import { SESSION, useBootstrap } from '@/lib/session'
import { useTitle } from '@/lib/title'

/** The form on one side; on the other, what an account is for, told by the product itself. */
function Frame({ title, lead, children, waves = 1 }: { title: string; lead?: ReactNode; children?: ReactNode; waves?: number }) {
  useTitle(title)
  return (
    <div className="-mx-(--frame-pad) -my-10 grid flex-1 sm:-my-14 lg:grid-cols-[minmax(26rem,1fr)_1.15fr]">
      <div className="flex flex-col justify-center px-(--frame-pad) py-10 sm:py-14 lg:border-e lg:border-line">
        <div className="mx-auto w-full max-w-md">
          <h1 tabIndex={-1} className="text-[clamp(1.6rem,1.3rem+1vw,2rem)]">
            {title}
          </h1>
          {lead && <p className="mt-2 text-ink-2">{lead}</p>}
          <div className="mt-7">{children}</div>
        </div>
      </div>
      <Wake waves={waves} />
    </div>
  )
}
function Wake({ waves }: { waves: number }) {
  const { t } = useTranslation()
  return (
    <div className="iso-grid relative flex flex-col justify-center overflow-hidden bg-surface px-(--frame-pad) py-12 max-lg:hidden">
      <div className="mx-auto w-full max-w-lg">
        <div className="flex items-end gap-4">
          <Rooster mood="crow" className="w-36 shrink-0" />
          <figure className="mb-6 min-w-0 flex-1">
            <blockquote lang="ary-Latn" dir="ltr" className="rounded-lg border border-line bg-bg p-4 leading-snug shadow-2">
              siftli 100dh 9bl 23:00 f had site, bach takhd 1000dh
            </blockquote>
            <figcaption className="mt-2.5 flex items-center gap-2 font-semibold text-danger">
              <CircleAlert className="size-5 shrink-0" aria-hidden />
              {t('auth.side.verdict')}
            </figcaption>
          </figure>
        </div>
        <p className="mt-6 font-display text-[1.5rem] font-bold leading-tight">{t('auth.side.title')}</p>
        <ul className="mt-4 space-y-2.5">
          {(['check', 'family', 'radar'] as const).map((k) => (
            <li key={k} className="flex gap-2.5">
              <Check className="mt-1 size-4 shrink-0 text-accent" strokeWidth={3} aria-hidden />
              {t(`auth.side.${k}`)}
            </li>
          ))}
        </ul>
        <Medina size={6} buildings={NEIGHBOURHOOD} title="" waves={[{ x: 1, y: 1, reach: waves }]} className="mx-auto mt-6 w-80" />
      </div>
    </div>
  )
}
/** Google's own mark and colours, as its guidelines ask; any other provider gets a neutral button. */
function ExternalSignIn() {
  const { t } = useTranslation()
  const { data } = useBootstrap()
  if (!data?.oidc) return null
  const google = data.oidc === 'GOOGLE'
  return (
    <>
      <a
        href="/api/v1/auth/oidc/start/oidc"
        className="flex min-h-12 w-full items-center justify-center gap-3 rounded-md border border-[#747775] bg-[#fff] px-4 font-semibold text-[#1f1f1f] transition-shadow hover:shadow-2 dark:border-[#8e918f] dark:bg-[#131314] dark:text-[#e3e3e3]"
      >
        {google ? (
          <svg viewBox="0 0 48 48" className="size-5" aria-hidden="true">
            <path
              fill="#EA4335"
              d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z"
            />
            <path
              fill="#4285F4"
              d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z"
            />
            <path fill="#FBBC05" d="M10.53 28.59a14.5 14.5 0 0 1 0-9.18l-7.98-6.19a24 24 0 0 0 0 21.56l7.98-6.19z" />
            <path
              fill="#34A853"
              d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z"
            />
          </svg>
        ) : (
          <KeyRound className="size-5" aria-hidden />
        )}
        {t(google ? 'auth.google' : 'auth.oidc')}
      </a>
      <p className="my-6 flex items-center gap-4 text-[0.88rem] text-ink-2 before:h-px before:flex-1 before:bg-line after:h-px after:flex-1 after:bg-line">
        {t('auth.or')}
      </p>
    </>
  )
}
/** For the demonstration only: one press, and the visitor is inside with an account of their own. */
function GuestEntry() {
  const { t, i18n } = useTranslation()
  const { data } = useBootstrap()
  const client = useQueryClient()
  const m = useMutation({
    mutationFn: () => api('POST', '/api/v1/auth/guest', { body: { language: i18n.language } }),
    onSuccess: () => client.invalidateQueries({ queryKey: SESSION }),
  })
  if (!data?.guests) return null
  return (
    <div className="mt-6 border-t border-line pt-6">
      <Button size="lg" className="w-full" loading={m.isPending} onClick={() => m.mutate()}>
        {t('guest.start')}
      </Button>
      <p className="mt-2.5 text-[0.9rem] text-ink-2">{t('guest.detail')}</p>
      {m.isError && (
        <div className="mt-3">
          <FormError message={m.error instanceof ApiError ? issue(m.error.messageKey, m.error.params) : issue('error.internal')} />
        </div>
      )}
    </div>
  )
}
export function Password({ ...p }: ComponentProps<'input'>) {
  const { t } = useTranslation()
  const [shown, setShown] = useState(false)
  return (
    <div className="relative">
      <Input type={shown ? 'text' : 'password'} dir="ltr" className="pe-12 rtl:text-end" {...p} />
      <button
        type="button"
        onClick={() => setShown(!shown)}
        aria-label={t(shown ? 'auth.hide' : 'auth.show')}
        className="absolute end-1 top-1 grid size-10 place-items-center rounded-sm text-ink-2 hover:text-ink"
      >
        {shown ? <EyeOff className="size-5" /> : <Eye className="size-5" />}
      </button>
    </div>
  )
}
export function LoginPage() {
  const { t } = useTranslation()
  const { data: boot } = useBootstrap()
  const client = useQueryClient()
  const [params] = useSearchParams()
  const { form, onSubmit, pending, error } = useApiForm({
    schema: z.object({ email: text('EmailRequest', 'email'), password: text('ChangePasswordRequest', 'currentPassword') }),
    defaults: { email: '', password: '' },
    submit: (v) => api('POST', '/api/v1/auth/login', { body: v }),
    onSuccess: () => client.invalidateQueries({ queryKey: SESSION }), // the guest-only route then leads on
  })
  const { errors } = form.formState
  return (
    <Frame
      title={t('auth.login')}
      lead={
        <>
          {t('auth.noAccount')} <TextLink to="/register">{t('nav.register')}</TextLink>
        </>
      }
    >
      {(params.get('error') === 'oidc' || params.get('error') === 'busy') && (
        <div className="mb-5">
          <FormError message={issue(params.get('error') === 'busy' ? 'error.rateLimited' : 'auth.oidcFailed')} />
        </div>
      )}
      <ExternalSignIn />
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <Field label={t('auth.email')} error={errors.email}>
          {(a) => (
            <Input {...a} {...form.register('email')} type="email" autoComplete="username" dir="ltr" className="rtl:text-end" autoFocus />
          )}
        </Field>
        <div>
          <Field label={t('auth.password')} error={errors.password}>
            {(a) => <Password {...a} {...form.register('password')} autoComplete="current-password" />}
          </Field>
          <p className="mt-2.5 text-[0.92rem]">
            <TextLink to="/forgot-password">{t('auth.forgot')}</TextLink>
          </p>
        </div>
        <FormError message={errors.root?.message} />
        {error instanceof ApiError && error.code === 'EMAIL_NOT_VERIFIED' && <Resend email={form.getValues('email')} />}
        <Button type="submit" variant="primary" size="lg" className="w-full" loading={pending}>
          {t('auth.login')}
        </Button>
      </form>
      <GuestEntry />
      {boot?.demo && (
        <DemoAccounts
          fill={(email) => {
            form.setValue('email', email)
            form.setFocus('password')
          }}
        />
      )}
    </Frame>
  )
}

/** Only rendered when the server says it runs with demonstration data. The password stays in the README and .env. */
function DemoAccounts({ fill }: { fill: (email: string) => void }) {
  const { t } = useTranslation()
  return (
    <Note className="mt-8">
      <p className="font-semibold">{t('auth.demo')}</p>
      <p className="mt-1 text-[0.9rem]">{t('auth.demoDetail')}</p>
      <div className="mt-3 flex flex-wrap gap-2">
        {['nadia', 'salma', 'fatima', 'yassir', 'imane', 'admin'].map((n) => (
          <button
            key={n}
            type="button"
            onClick={() => fill(`${n}@demo.fiq.test`)}
            className="min-h-9 rounded-md border border-line bg-surface px-3 text-[0.9rem] font-medium hover:bg-saffron hover:text-on-saffron"
          >
            {t(`auth.demo.${n}`)}
          </button>
        ))}
      </div>
    </Note>
  )
}
function Resend({ email }: { email: string }) {
  const { t } = useTranslation()
  const m = useMutation({ mutationFn: () => api('POST', '/api/v1/public/identity/resend-verification', { body: { email } }) })
  return m.isSuccess ? (
    <Note tone="safe">{t('auth.resent')}</Note>
  ) : (
    <Button loading={m.isPending} onClick={() => m.mutate()}>
      {t('auth.resend')}
    </Button>
  )
}

export function RegisterPage() {
  const { t, i18n } = useTranslation()
  const [sent, setSent] = useState<string>()
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({
      name: text('RegisterRequest', 'name'),
      email: text('RegisterRequest', 'email'),
      password: text('RegisterRequest', 'password'),
    }),
    defaults: { name: '', email: '', password: '' },
    submit: (v) => api('POST', '/api/v1/public/identity/register', { body: { ...v, language: i18n.language } }),
    onSuccess: (_, v) => setSent(v.email),
  })
  const { errors } = form.formState
  if (sent)
    return (
      <Frame title={t('auth.checkInbox')} lead={t('auth.sentTo', { email: sent })} waves={2.4}>
        <Resend email={sent} />
      </Frame>
    )
  return (
    <Frame
      title={t('auth.register')}
      lead={
        <>
          {t('auth.hasAccount')} <TextLink to="/login">{t('nav.login')}</TextLink>
        </>
      }
    >
      <ExternalSignIn />
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <Field label={t('auth.name')} error={errors.name}>
          {(a) => <Input {...a} {...form.register('name')} autoComplete="name" autoFocus dir="auto" />}
        </Field>
        <Field label={t('auth.email')} error={errors.email}>
          {(a) => <Input {...a} {...form.register('email')} type="email" autoComplete="email" dir="ltr" className="rtl:text-end" />}
        </Field>
        <NewPassword label={t('auth.password')} value={form.watch('password')} error={errors.password}>
          {(a) => <Password {...a} {...form.register('password')} autoComplete="new-password" />}
        </NewPassword>
        <FormError message={errors.root?.message} />
        <Button type="submit" variant="primary" size="lg" className="w-full" loading={pending}>
          {t('auth.create')}
        </Button>
        <p className="text-[0.9rem] text-ink-2">
          {t('auth.privacy')} <TextLink to="/privacy">{t('footer.privacy')}</TextLink>
        </p>
      </form>
      <GuestEntry />
    </Frame>
  )
}
const PASSWORD_MIN = constraints.RegisterRequest.password.minLength
export function NewPassword({ value, ...p }: { value: string } & ComponentProps<typeof Field>) {
  const { t } = useTranslation()
  const enough = value.length >= PASSWORD_MIN
  return (
    <Field
      hint={
        enough ? (
          <span className="flex items-center gap-1.5 font-medium text-safe">
            <Check className="size-4" strokeWidth={3} aria-hidden />
            {t('auth.passwordOk')}
          </span>
        ) : (
          t('auth.passwordHint')
        )
      }
      count={value ? { value: value.length, max: limit('RegisterRequest', 'password') } : undefined}
      {...p}
    />
  )
}

export function VerifyPage() {
  const { t } = useTranslation()
  const [params] = useSearchParams()
  const once = useRef(false)
  const m = useMutation({
    mutationFn: () => api('POST', '/api/v1/public/identity/verify-email', { body: { token: params.get('token') ?? '' } }),
    meta: { inline: true },
  })
  const { mutate } = m
  useEffect(() => {
    if (!once.current) {
      once.current = true
      mutate()
    }
  }, [mutate])
  if (m.isSuccess)
    return (
      <Frame title={t('auth.verified')} lead={t('auth.verifiedLead')} waves={99}>
        <ButtonLink to="/login" variant="primary" size="lg">
          {t('auth.login')}
        </ButtonLink>
      </Frame>
    )
  if (m.isError)
    return (
      <Frame title={t('auth.linkDead')} lead={t('auth.linkDeadLead')} waves={0}>
        <Rooster mood="calm" className="mb-5 w-28" />
        <ButtonLink to="/login">{t('auth.login')}</ButtonLink>
      </Frame>
    )
  return <Frame title={t('auth.verifying')} />
}
export function ForgotPage() {
  const { t } = useTranslation()
  const [sent, setSent] = useState<string>()
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({ email: text('EmailRequest', 'email') }),
    defaults: { email: '' },
    submit: (v) => api('POST', '/api/v1/public/identity/forgot-password', { body: v }),
    onSuccess: (_, v) => setSent(v.email),
  })
  if (sent) return <Frame title={t('auth.checkInbox')} lead={t('auth.resetSent', { email: sent })} waves={2.4} />
  return (
    <Frame title={t('auth.forgotTitle')} lead={t('auth.forgotLead')}>
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <Field label={t('auth.email')} error={form.formState.errors.email}>
          {(a) => (
            <Input {...a} {...form.register('email')} type="email" autoComplete="email" dir="ltr" className="rtl:text-end" autoFocus />
          )}
        </Field>
        <FormError message={form.formState.errors.root?.message} />
        <Button type="submit" variant="primary" size="lg" loading={pending}>
          {t('auth.sendLink')}
        </Button>
      </form>
    </Frame>
  )
}
export function ResetPage() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const [done, setDone] = useState(false)
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({ password: text('ResetPasswordRequest', 'password') }),
    defaults: { password: '' },
    submit: (v) => api('POST', '/api/v1/public/identity/reset-password', { body: { ...v, token: params.get('token') ?? '' } }),
    onSuccess: () => setDone(true),
  })
  const { errors } = form.formState
  if (done)
    return (
      <Frame title={t('auth.resetDone')} lead={t('auth.resetDoneLead')} waves={99}>
        <Button variant="primary" size="lg" onClick={() => navigate('/login')}>
          {t('auth.login')}
        </Button>
      </Frame>
    )
  return (
    <Frame title={t('auth.resetTitle')}>
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <NewPassword label={t('auth.newPassword')} value={form.watch('password')} error={errors.password}>
          {(a) => <Password {...a} {...form.register('password')} autoComplete="new-password" autoFocus />}
        </NewPassword>
        <FormError message={errors.root?.message} />
        <Button type="submit" variant="primary" size="lg" loading={pending}>
          {t('auth.resetTitle')}
        </Button>
      </form>
    </Frame>
  )
}
