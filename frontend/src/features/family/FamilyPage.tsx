import { useQuery } from '@tanstack/react-query'
import { Phone, UserPlus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { z } from 'zod'
import { ISLANDS, Medina } from '@/design/Medina'
import {
  Badge,
  Button,
  ButtonLink,
  Card,
  Choices,
  Confirm,
  Dialog,
  EmptyState,
  Field,
  FormError,
  Input,
  Loaded,
  Note,
  PageHead,
  Panel,
  Switch,
} from '@/design/ui'
import { useAct } from '@/lib/act'
import { api, ApiError, get, type Family, type Risk } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { limit, text, useApiForm } from '@/lib/forms'
import { SESSION, useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'
import { RiskBadge } from '../check/Verdict'

const KEY = ['family']
type Level = 'NONE' | 'SUMMARY' | 'FULL'

export function FamilyPage() {
  const { t } = useTranslation()
  useTitle(t('nav.family'))
  const me = useMe()!
  const q = useQuery({ queryKey: KEY, queryFn: ({ signal }) => get<Family>('/api/v1/family', signal), enabled: !!me.account?.familyId })
  if (!me.account?.familyId) return <Create />
  return <Loaded query={q}>{(f) => <Group family={f} />}</Loaded>
}

function Create() {
  const { t } = useTranslation()
  const { form, onSubmit, pending } = useCreate()
  const { errors } = form.formState
  return (
    <>
      <PageHead title={t('family.createTitle')}>{t('family.createLead')}</PageHead>
      <Card className="grid items-center gap-x-12 gap-y-8 md:grid-cols-[1.3fr_1fr]">
        <div>
          <form onSubmit={onSubmit} noValidate className="space-y-5">
            <Field
              label={t('family.name')}
              error={errors.name}
              count={form.watch('name') ? { value: form.watch('name').length, max: limit('FamilyRequest', 'name') } : undefined}
            >
              {(a) => <Input {...a} {...form.register('name')} placeholder={t('family.namePlaceholder')} dir="auto" />}
            </Field>
            <FormError message={errors.root?.message} />
            <Button type="submit" variant="primary" size="lg" loading={pending}>
              {t('family.create')}
            </Button>
          </form>
          <p className="hand mt-6">{t('landing.familyNote')}</p>
        </div>
        <Medina
          size={3}
          buildings={ISLANDS[1]!.buildings}
          title=""
          waves={[{ x: 1, y: 1, reach: 9 }]}
          className="mx-auto max-w-80 max-md:hidden"
        />
      </Card>
    </>
  )
}
function useCreate() {
  const act = useAct((v: { name: string }) => api('POST', '/api/v1/family', { body: v }), { refresh: [SESSION, KEY] })
  return useApiForm({ schema: z.object({ name: text('FamilyRequest', 'name') }), defaults: { name: '' }, submit: act.mutateAsync })
}

function Group({ family: f }: { family: Family }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const me = useMe()!
  const [inviting, setInviting] = useState(false)
  const owner = f.ownerId === me.user.id
  const mine = f.members.find((m) => m.userId === me.user.id)!
  const consent = useAct((v: { shareLevel: Level; receiveAlerts: boolean }) => api('PUT', '/api/v1/family/consent', { body: v }), {
    done: 'common.saved',
    refresh: [KEY],
  })
  const remove = useAct((id: string) => api('DELETE', `/api/v1/family/members/${id}`), { refresh: [SESSION, KEY] })
  const revoke = useAct((id: string) => api('DELETE', `/api/v1/family/invitations/${id}`), { done: 'invite.revoked', refresh: [KEY] })
  const full = f.members.length + f.invitations.length >= f.seats
  return (
    <>
      <PageHead
        title={f.name}
        action={
          owner && (
            <Button variant="primary" onClick={() => setInviting(true)} disabled={full}>
              <UserPlus className="size-5" /> {t('family.invite')}
            </Button>
          )
        }
      >
        {t('family.seats', { used: f.members.length + f.invitations.length, seats: f.seats })}
      </PageHead>
      {owner && full && (
        <Note className="mb-5 flex flex-wrap items-center justify-between gap-3">
          {t('family.full')}
          <ButtonLink to="/pricing" size="sm">
            {t('nav.pricing')}
          </ButtonLink>
        </Note>
      )}
      <Panel title={t('family.alerts')} flush>
        {f.alerts.length === 0 ? (
          <EmptyState bare title={t('family.quiet')}>
            {t('family.quietDetail')}
          </EmptyState>
        ) : (
          <ul className="divide-y divide-line">
            {f.alerts.map((a, n) => (
              <li key={a.id} className="p-5">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <p className="font-semibold">
                    <bdi>{a.memberName}</bdi> · <span className="font-normal text-ink-2">{fmt.ago(a.at)}</span>
                  </p>
                  <RiskBadge risk={a.risk as Risk} />
                </div>
                <p className="mt-1.5">
                  {t(a.manual ? 'family.alertManual' : 'family.alertAuto', { category: t(`category.${a.category}`) })}
                </p>
                {a.message && (
                  <blockquote dir="auto" className="mt-3 rounded-md bg-sunken px-4 py-3 text-[0.95rem] [overflow-wrap:anywhere]">
                    {a.message}
                  </blockquote>
                )}
                {n === 0 && a.memberId !== me.user.id && (
                  <p className="mt-3 flex items-center gap-2 text-[0.94rem] font-medium">
                    <Phone className="size-4.5 text-accent" aria-hidden />
                    {t('family.call')}
                  </p>
                )}
              </li>
            ))}
          </ul>
        )}
      </Panel>
      <div className="mt-5 grid items-start gap-5 xl:grid-cols-2">
        <Panel title={t('family.mine')} detail={t('family.mineDetail')}>
          <Choices<Level>
            label={t('family.mine')}
            value={mine.shareLevel}
            onChange={(shareLevel) => consent.mutate({ shareLevel, receiveAlerts: mine.receiveAlerts })}
            options={(['NONE', 'SUMMARY', 'FULL'] as const).map((l) => ({
              value: l,
              title: t(`consent.${l}.title`),
              detail: t(`consent.${l}.detail`),
            }))}
          />
          <div className="mt-5 border-t border-line pt-5">
            <Switch
              checked={mine.receiveAlerts}
              disabled={consent.isPending}
              onChange={(receiveAlerts) => consent.mutate({ shareLevel: mine.shareLevel, receiveAlerts })}
              label={t('family.receive')}
              detail={t('family.receiveDetail')}
            />
          </div>
        </Panel>
        <Panel
          title={t('family.members')}
          flush
          action={
            owner && (
              <Confirm
                title={t('family.deleteTitle')}
                action={t('common.delete')}
                onConfirm={() => remove.mutateAsync(me.user.id)}
                trigger={(open) => (
                  <Button size="sm" variant="quiet" onClick={open}>
                    {t('family.delete')}
                  </Button>
                )}
              >
                {t('family.deleteDetail')}
              </Confirm>
            )
          }
        >
          <ul className="divide-y divide-line">
            {f.members.map((m) => (
              <li key={m.userId} className="flex flex-wrap items-center justify-between gap-3 px-5 py-3">
                <span>
                  <bdi className="font-semibold">{m.name}</bdi> {m.owner && <Badge>{t('family.owner')}</Badge>}
                  <span className="block text-[0.9rem] text-ink-2">{t(`consent.${m.shareLevel}.short`)}</span>
                </span>
                {(owner ? !m.owner : m.userId === me.user.id) && (
                  <Confirm
                    title={t(m.userId === me.user.id ? 'family.leaveTitle' : 'family.removeTitle', { name: m.name })}
                    action={t(m.userId === me.user.id ? 'family.leave' : 'common.remove')}
                    onConfirm={() => remove.mutateAsync(m.userId)}
                    trigger={(open) => (
                      <Button size="sm" variant="quiet" onClick={open}>
                        {t(m.userId === me.user.id ? 'family.leave' : 'common.remove')}
                      </Button>
                    )}
                  >
                    {t('family.removeDetail')}
                  </Confirm>
                )}
              </li>
            ))}
            {f.invitations.map((i) => (
              <li key={i.id} className="flex flex-wrap items-center justify-between gap-3 px-5 py-3">
                <span>
                  <bdi className="ltr-data">{i.email}</bdi>
                  <span className="block text-[0.9rem] text-ink-2">{t('invite.pending', { date: fmt.date(i.expiresAt) })}</span>
                </span>
                {owner && (
                  <Button size="sm" variant="quiet" onClick={() => revoke.mutate(i.id)}>
                    {t('invite.revoke')}
                  </Button>
                )}
              </li>
            ))}
          </ul>
        </Panel>
      </div>
      <Invite open={inviting} onClose={() => setInviting(false)} />
    </>
  )
}
function Invite({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { t } = useTranslation()
  const act = useAct((v: { email: string }) => api('POST', '/api/v1/family/invitations', { body: v }), {
    done: 'invite.sent',
    refresh: [KEY],
    onSuccess: () => {
      form.reset()
      onClose()
    },
  })
  const { form, onSubmit, pending, error } = useApiForm({
    schema: z.object({ email: text('FamilyInviteRequest', 'email') }),
    defaults: { email: '' },
    submit: act.mutateAsync,
  })
  const { errors } = form.formState
  return (
    <Dialog open={open} onClose={onClose} title={t('family.invite')}>
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <p className="text-ink-2">{t('family.inviteDetail')}</p>
        <Field label={t('auth.email')} error={errors.email}>
          {(a) => <Input {...a} {...form.register('email')} type="email" dir="ltr" className="rtl:text-end" />}
        </Field>
        <FormError message={errors.root?.message} />
        {error instanceof ApiError && error.code === 'PLAN_LIMIT' && <ButtonLink to="/pricing">{t('nav.pricing')}</ButtonLink>}
        <Button type="submit" variant="primary" loading={pending}>
          {t('invite.send')}
        </Button>
      </form>
    </Dialog>
  )
}
