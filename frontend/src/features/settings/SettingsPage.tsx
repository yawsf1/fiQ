import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { NavLink, useParams } from 'react-router'
import { z } from 'zod'
import { cx } from '@/design/cx'
import { Badge, Button, Field, FormError, Input, Loaded, PageHead, Panel, Segmented, Select, Switch } from '@/design/ui'
import { useAct } from '@/lib/act'
import { api, get, type DeviceSession, type Overview, type SecurityEvent } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { text, useApiForm } from '@/lib/forms'
import { LANGUAGES, setLanguage, type Language } from '@/lib/i18n'
import { SESSION, useMe } from '@/lib/session'
import { setTheme, useTheme } from '@/lib/theme'
import { useTitle } from '@/lib/title'
import { NotFound } from '@/app/NotFound'
import { NewPassword, Password } from '../auth/pages'
import { BillingPanel } from '../billing/BillingPanel'
import { REGIONS } from '../check/kinds'

const TABS = ['profile', 'security', 'billing'] as const
export function SettingsPage() {
  const { t } = useTranslation()
  useTitle(t('nav.settings'))
  const { tab = 'profile' } = useParams()
  if (!TABS.includes(tab as never)) return <NotFound />
  return (
    <>
      <PageHead scene="settings" title={t('nav.settings')} />
      <nav aria-label={t('nav.settings')} className="mb-6 flex flex-wrap gap-x-6 gap-y-2 border-b border-line [scrollbar-width:none]">
        {TABS.map((x) => (
          <NavLink
            key={x}
            to={x === 'profile' ? '/settings' : `/settings/${x}`}
            end
            className={({ isActive }) =>
              cx(
                '-mb-px whitespace-nowrap border-b-2 pb-2.5 text-[0.95rem] font-semibold',
                isActive ? 'border-accent text-ink' : 'border-transparent text-ink-2 hover:text-ink',
              )
            }
          >
            {t(`settings.${x}`)}
          </NavLink>
        ))}
      </nav>
      {tab === 'profile' ? <Profile /> : tab === 'security' ? <Security /> : <BillingPanel />}
    </>
  )
}

type P = Overview['profile']
function Profile() {
  const { t, i18n } = useTranslation()
  const me = useMe()!
  const { choice } = useTheme()
  const p = me.account?.profile
  const save = useAct(
    (v: Partial<P>) => api('PUT', '/api/v1/account/profile', { body: { ...p, language: i18n.language, theme: choice, ...v } }),
    { done: 'common.saved', refresh: [SESSION] },
  )
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({ name: text('ProfileRequest', 'name') }),
    defaults: { name: p?.name ?? me.user.name },
    submit: save.mutateAsync,
  })
  if (!p) return <FormError message={JSON.stringify({ key: 'error.serviceUnavailable' })} />
  return (
    <div className="grid items-start gap-5 xl:grid-cols-2">
      <Panel title={t('settings.profile')}>
        <form onSubmit={onSubmit} noValidate className="flex flex-wrap items-start gap-3">
          <div className="min-w-60 flex-1">
            <Field label={t('auth.name')} error={form.formState.errors.name} hint={<span className="ltr-data">{me.user.email}</span>}>
              {(a) => <Input {...a} {...form.register('name')} dir="auto" />}
            </Field>
          </div>
          <Button type="submit" loading={pending} disabled={!form.formState.isDirty} className="mt-[1.85rem]">
            {t('common.save')}
          </Button>
          <FormError message={form.formState.errors.root?.message} />
        </form>
      </Panel>
      <Panel title={t('settings.look')}>
        <div className="flex flex-wrap gap-x-10 gap-y-5">
          <div>
            <p className="mb-2 font-semibold">{t('settings.language')}</p>
            <Segmented<Language>
              label={t('settings.language')}
              value={i18n.language as Language}
              onChange={(l) => {
                void setLanguage(l)
                save.mutate({ language: l })
              }}
              options={LANGUAGES.map((l) => ({ value: l.code, label: l.label }))}
            />
          </div>
          <div>
            <p className="mb-2 font-semibold">{t('settings.theme')}</p>
            <Segmented
              label={t('settings.theme')}
              value={choice}
              onChange={(c) => {
                setTheme(c)
                save.mutate({ theme: c })
              }}
              options={(['light', 'dark', 'system'] as const).map((c) => ({ value: c, label: t(`theme.${c}`) }))}
            />
          </div>
        </div>
      </Panel>
      <Panel title={t('settings.sharing')}>
        <div className="space-y-5">
          <Switch
            checked={p.contribute}
            disabled={save.isPending}
            onChange={(contribute) => save.mutate({ contribute })}
            label={t('settings.contribute')}
            detail={t('settings.contributeDetail')}
          />
          <div>
            <Field label={t('settings.region')} hint={t('settings.regionDetail')}>
              {({ id }) => (
                <Select
                  id={id}
                  value={p.region ?? 'NONE'}
                  onChange={(r) => save.mutate({ region: (r === 'NONE' ? null : r) as P['region'] })}
                  options={[
                    { value: 'NONE', label: t('settings.noRegion') },
                    ...REGIONS.map((r) => ({ value: r as string, label: t(`region.${r}`) })),
                  ]}
                />
              )}
            </Field>
          </div>
        </div>
      </Panel>
      <Panel title={t('nav.notifications')}>
        <div className="space-y-5">
          <Switch
            checked={p.emailAlerts}
            disabled={save.isPending}
            onChange={(emailAlerts) => save.mutate({ emailAlerts })}
            label={t('settings.email')}
            detail={t('settings.emailDetail')}
          />
          <Switch
            checked={p.campaignAlerts}
            disabled={save.isPending}
            onChange={(campaignAlerts) => save.mutate({ campaignAlerts })}
            label={t('settings.campaign')}
            detail={t('settings.campaignDetail')}
          />
        </div>
      </Panel>
    </div>
  )
}

/** "Firefox · Linux" instead of a user-agent string. */
export function device(agent: string | null) {
  if (!agent) return null
  const browser = /Edg\//.test(agent)
    ? 'Edge'
    : /OPR\//.test(agent)
      ? 'Opera'
      : /Firefox\//.test(agent)
        ? 'Firefox'
        : /Chrom(e|ium)\//.test(agent)
          ? 'Chrome'
          : /Safari\//.test(agent)
            ? 'Safari'
            : null
  const os = /Android/.test(agent)
    ? 'Android'
    : /iPhone|iPad/.test(agent)
      ? 'iOS'
      : /Windows/.test(agent)
        ? 'Windows'
        : /Mac OS/.test(agent)
          ? 'macOS'
          : /Linux/.test(agent)
            ? 'Linux'
            : null
  return [browser, os].filter(Boolean).join(' · ') || null
}
function Security() {
  const { t } = useTranslation()
  const f = useFormat()
  const sessions = useQuery({ queryKey: ['sessions'], queryFn: ({ signal }) => get<DeviceSession[]>('/api/v1/auth/sessions', signal) })
  const events = useQuery({
    queryKey: ['security-events'],
    queryFn: ({ signal }) => get<SecurityEvent[]>('/api/v1/identity/security-events', signal),
  })
  const end = useAct((id: string) => api('DELETE', `/api/v1/auth/sessions/${id}`), { done: 'security.ended', refresh: [['sessions']] })
  return (
    <div className="grid items-start gap-5 xl:grid-cols-2">
      <PasswordForm />
      <Panel title={t('security.devices')} flush>
        <Loaded query={sessions}>
          {(d) => (
            <ul className="divide-y divide-line">
              {d.map((s) => (
                <li key={s.id} className="flex flex-wrap items-center justify-between gap-3 px-5 py-3">
                  <span>
                    <span className="font-medium">{device(s.agent) ?? t('security.unknownDevice')}</span>
                    <span className="block text-[0.9rem] text-ink-2">{t('security.lastSeen', { when: f.ago(s.lastSeenAt) })}</span>
                  </span>
                  {s.current ? (
                    <Badge tone="safe">{t('security.current')}</Badge>
                  ) : (
                    <Button size="sm" onClick={() => end.mutate(s.id)}>
                      {t('security.end')}
                    </Button>
                  )}
                </li>
              ))}
            </ul>
          )}
        </Loaded>
      </Panel>
      <Panel title={t('security.activity')} flush className="xl:col-span-2">
        <Loaded query={events}>
          {(d) => (
            <ul className="divide-y divide-line">
              {d.slice(0, 12).map((e, i) => (
                <li key={i} className="flex flex-wrap justify-between gap-x-4 px-5 py-2.5 text-[0.94rem]">
                  <span>{t(`security.${e.type}`)}</span>
                  <span className="text-ink-2">{[device(e.agent), f.dateTime(e.at)].filter(Boolean).join(' · ')}</span>
                </li>
              ))}
            </ul>
          )}
        </Loaded>
      </Panel>
    </div>
  )
}
function PasswordForm() {
  const { t } = useTranslation()
  const save = useAct((v: object) => api('POST', '/api/v1/identity/password', { body: v }), {
    done: 'security.changed',
    refresh: [SESSION],
  })
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({
      currentPassword: text('ChangePasswordRequest', 'currentPassword'),
      newPassword: text('ChangePasswordRequest', 'newPassword'),
    }),
    defaults: { currentPassword: '', newPassword: '' },
    submit: save.mutateAsync,
    onSuccess: () => form.reset(),
  })
  const { errors } = form.formState
  return (
    <Panel title={t('security.password')} detail={t('security.passwordDetail')}>
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <Field label={t('security.currentPassword')} error={errors.currentPassword}>
          {(a) => <Password {...a} {...form.register('currentPassword')} autoComplete="current-password" />}
        </Field>
        <NewPassword label={t('auth.newPassword')} value={form.watch('newPassword')} error={errors.newPassword}>
          {(a) => <Password {...a} {...form.register('newPassword')} autoComplete="new-password" />}
        </NewPassword>
        <FormError message={errors.root?.message} />
        <Button type="submit" loading={pending}>
          {t('security.change')}
        </Button>
      </form>
    </Panel>
  )
}
