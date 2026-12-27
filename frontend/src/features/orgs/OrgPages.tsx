import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { PhoneCall, Plus, ShieldCheck, UserPlus } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams } from 'react-router'
import { z } from 'zod'
import { BarChart } from '@/design/BarChart'
import { Figure } from '@/design/scenes'
import {
  Badge,
  Button,
  ButtonLink,
  Card,
  Checkbox,
  Confirm,
  CopyField,
  DemoTag,
  Dialog,
  EmptyState,
  Field,
  FormError,
  Input,
  Loaded,
  Meter,
  Note,
  PageHead,
  Pagination,
  Panel,
  Segmented,
  Select,
  Stat,
  Table,
  TextLink,
} from '@/design/ui'
import { useAct } from '@/lib/act'
import {
  api,
  get,
  query,
  type ApiKey,
  type AuditView,
  type CheckItem,
  type Invitation,
  type Member,
  type NewKey,
  type Org,
  type Page,
  type PaymentAlert,
  type Usage,
} from '@/lib/api'
import { useFormat } from '@/lib/format'
import { issue, limit, text, useApiForm } from '@/lib/forms'
import { SESSION, useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'
import { BillingPanel } from '../billing/BillingPanel'

type Verdict = CheckItem['verdict']
type Role = Org['role']
const VERDICTS: Verdict[] = ['NO_KNOWN_RISK', 'CAUTION', 'HIGH_RISK', 'CONFIRMED_CAMPAIGN']
const ROLES: Role[] = ['OWNER', 'ADMIN', 'ANALYST', 'DEVELOPER', 'VIEWER']

/** Resolves the organisation from the URL; anything the person does not belong to looks exactly like a missing page. */
export function useOrg() {
  const { orgId } = useParams()
  return useMe()?.account?.organizations.find((o) => o.id === orgId)
}
/** The route guard has already checked membership and role. */
export function WithOrg({ children }: { children: (o: Org) => ReactNode }) {
  const o = useOrg()
  return o ? <>{children(o)}</> : null
}
export function VerdictBadge({ verdict }: { verdict: Verdict }) {
  const { t } = useTranslation()
  return <Badge tone={verdict === 'NO_KNOWN_RISK' ? 'neutral' : verdict === 'CAUTION' ? 'warn' : 'danger'}>{t(`verdict.${verdict}`)}</Badge>
}

const SECTORS = ['BANK', 'FINTECH', 'COMMERCE', 'TELECOM', 'PUBLIC', 'OTHER'] as const
function useOrgForm(submit: (v: { name: string; sector: (typeof SECTORS)[number] }) => Promise<unknown>, org?: Org) {
  return useApiForm({
    schema: z.object({ name: text('OrgRequest', 'name'), sector: z.enum(SECTORS) }),
    defaults: { name: org?.name ?? '', sector: org?.sector ?? 'BANK' },
    submit,
  })
}
function OrgFields({ form }: { form: ReturnType<typeof useOrgForm>['form'] }) {
  const { t } = useTranslation()
  const { errors } = form.formState
  const name = form.watch('name')
  return (
    <>
      <Field label={t('org.name')} error={errors.name} count={name ? { value: name.length, max: limit('OrgRequest', 'name') } : undefined}>
        {(a) => <Input {...a} {...form.register('name')} dir="auto" autoComplete="organization" />}
      </Field>
      <Field label={t('org.sector')}>
        {({ id }) => (
          <Select
            id={id}
            value={form.watch('sector')}
            onChange={(v) => form.setValue('sector', v, { shouldDirty: true })}
            options={SECTORS.map((s) => ({ value: s, label: t(`sector.${s}`) }))}
          />
        )}
      </Field>
      <FormError message={errors.root?.message} />
    </>
  )
}
export function NewOrgPage() {
  const { t } = useTranslation()
  useTitle(t('org.new'))
  const navigate = useNavigate()
  const act = useAct((v: object) => api<Org>('POST', '/api/v1/orgs', { body: v }), {
    refresh: [SESSION],
    onSuccess: (o) => navigate(`/org/${o.id}`),
  })
  const { form, onSubmit, pending } = useOrgForm(act.mutateAsync)
  return (
    <>
      <PageHead scene="bank" title={t('org.new')}>
        {t('org.newLead')}
      </PageHead>
      <form onSubmit={onSubmit} noValidate className="space-y-5 rounded-lg border border-line bg-surface p-5 sm:p-6">
        <OrgFields form={form} />
        <Button type="submit" variant="primary" size="lg" loading={pending}>
          {t('org.create')}
        </Button>
      </form>
    </>
  )
}

export function OrgOverview() {
  return <WithOrg>{(o) => <Overview o={o} />}</WithOrg>
}
function Overview({ o }: { o: Org }) {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(o.name)
  const q = useQuery({
    queryKey: ['org', o.id, 'usage'],
    queryFn: ({ signal }) => get<Usage>(`/api/v1/orgs/${o.id}/usage`, signal),
    refetchInterval: 5000,
  })
  const alerts = useQuery({
    queryKey: ['org', o.id, 'alerts', 'open'],
    queryFn: ({ signal }) => get<Page<PaymentAlert>>(`/api/v1/orgs/${o.id}/alerts?open=true`, signal),
    refetchInterval: 5000,
  })
  return (
    <>
      <PageHead scene="bank" title={o.name} action={o.demo && <DemoTag />}>
        {t('org.planLine', { plan: t(`plan.${o.plan}`), role: t(`role.${o.role}`) })}
      </PageHead>
      <Loaded query={q}>
        {(u) => {
          const total = u.verdicts.reduce((s, v) => s + v.count, 0)
          if (!total) return <Start o={o} />
          const near = u.used / u.quota
          return (
            <div className="space-y-5">
              <div className="grid gap-5 xl:grid-cols-[1fr_1.35fr]">
                <section className="flex flex-col justify-center rounded-lg bg-band p-6 text-on-band sm:p-8">
                  <h2 className="font-sans text-[1rem] font-medium tracking-normal">{t('org.held30')}</h2>
                  <p className="mt-2 font-display text-[clamp(1.9rem,1.2rem+2vw,2.7rem)] font-bold leading-none whitespace-nowrap tabular-nums text-saffron">
                    {f.mad(u.prevented.heldAmountMad)}
                  </p>
                  <p className="mt-4 text-[0.95rem]">
                    {t('org.heldDetail', { n: f.number(u.prevented.held), warned: f.number(u.prevented.warned) })}
                  </p>
                </section>
                <ToCall o={o} alerts={alerts.data} />
              </div>
              <div className="grid gap-5 sm:grid-cols-2 xl:grid-cols-4">
                <Stat label={t('org.quota')} value={f.number(u.used)} detail={t('org.quotaOf', { n: f.number(u.quota) })}>
                  <div className="mt-2.5">
                    <Meter value={near} label={t('org.quota')} tone={near > 0.9 ? 'danger' : near > 0.75 ? 'warn' : 'accent'} />
                  </div>
                </Stat>
                <Stat
                  label={t('org.flagged30')}
                  value={f.number(u.days.reduce((s, d) => s + d.flagged, 0))}
                  detail={t('org.of', { n: f.number(u.days.reduce((s, d) => s + d.calls, 0)) })}
                />
                <Stat
                  label={t('org.openAlerts')}
                  value={alerts.data ? f.number(alerts.data.total) : '—'}
                  tone={alerts.data?.total ? 'danger' : undefined}
                  detail={<TextLink to={`/org/${o.id}/alerts`}>{t('org.seeAlerts')}</TextLink>}
                />
                <Stat
                  label={t('org.latencyLabel')}
                  value={u.averageLatencyMs === null ? '—' : <span className="ltr-data">{f.number(u.averageLatencyMs)} ms</span>}
                  detail={t('org.latencyDetail')}
                />
              </div>
              {near > 0.75 && <Note tone="warn">{t('org.quotaNear')}</Note>}
              <div className="grid gap-5 xl:grid-cols-[1.8fr_1fr]">
                <Card>
                  <BarChart
                    label={t('org.calls30')}
                    partLabel={t('org.flagged')}
                    data={u.days.map((d) => ({ day: d.day, value: d.calls, part: d.flagged }))}
                    unit={(n) => t('org.callCount', { count: n, n: f.number(n) })}
                  />
                </Card>
                <Panel title={t('org.verdicts')} flush>
                  <ul className="divide-y divide-line">
                    {VERDICTS.map((v) => {
                      const n = u.verdicts.find((x) => x.verdict === v)?.count ?? 0
                      return (
                        <li key={v}>
                          <Link
                            to={`/org/${o.id}/checks?verdict=${v}`}
                            className="flex items-center justify-between gap-4 px-5 py-3 transition-colors hover:bg-sunken/60"
                          >
                            <VerdictBadge verdict={v} />
                            <span className="tabular-nums">
                              {f.number(n)} <span className="text-ink-2">({f.percent(n / total)})</span>
                            </span>
                          </Link>
                        </li>
                      )
                    })}
                  </ul>
                </Panel>
              </div>
            </div>
          )
        }}
      </Loaded>
    </>
  )
}
/** The work of the day, before any statistic: whose money may still be stopped. */
function ToCall({ o, alerts }: { o: Org; alerts?: Page<PaymentAlert> }) {
  const { t } = useTranslation()
  const f = useFormat()
  return (
    <Panel
      title={t('org.toCall')}
      flush
      action={alerts && alerts.total > 0 && <TextLink to={`/org/${o.id}/alerts`}>{t('org.seeAlerts')}</TextLink>}
    >
      {!alerts ? (
        <div className="p-5">
          <div className="skeleton h-28" />
        </div>
      ) : alerts.items.length === 0 ? (
        <EmptyState bare mood="calm" title={t('org.toCallNone')}>
          {t('org.toCallNoneDetail')}
        </EmptyState>
      ) : (
        <ul className="divide-y divide-line">
          {alerts.items.slice(0, 3).map((a) => (
            <li key={a.id}>
              <Link
                to={`/org/${o.id}/alerts`}
                className="flex flex-wrap items-center gap-x-5 gap-y-1.5 px-5 py-3.5 transition-colors hover:bg-sunken/60"
              >
                <span className="grid size-9 shrink-0 place-items-center rounded-md bg-danger-soft text-danger">
                  <PhoneCall className="size-4.5" aria-hidden />
                </span>
                <span className="min-w-0 flex-1 basis-40">
                  <bdi className="ltr-data block font-semibold">{a.subject}</bdi>
                  <span className="text-[0.88rem] text-ink-2">{f.ago(a.lastPaidAt)}</span>
                </span>
                <span className="font-display text-[1.1rem] font-semibold tabular-nums">{f.mad(a.amountMad)}</span>
                <VerdictBadge verdict={a.verdict} />
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Panel>
  )
}
function Start({ o }: { o: Org }) {
  const { t } = useTranslation()
  const p = `/org/${o.id}`
  return (
    <EmptyState
      title={t('org.empty')}
      action={
        <div className="actions">
          {['OWNER', 'ADMIN', 'ANALYST'].includes(o.role) && (
            <ButtonLink variant="primary" to={`${p}/simulator`}>
              {t('org.trySimulator')}
            </ButtonLink>
          )}
          <ButtonLink to={`${p}/docs`}>{t('org.docs')}</ButtonLink>
        </div>
      }
    >
      {t('org.emptyDetail')}
    </EmptyState>
  )
}

export function OrgChecks() {
  return <WithOrg>{(o) => <Checks o={o} />}</WithOrg>
}
function Checks({ o }: { o: Org }) {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('org.checks'))
  const [page, setPage] = useState(0)
  const [verdict, setVerdict] = useState<Verdict | 'ALL'>(
    () => VERDICTS.find((v) => v === new URLSearchParams(location.search).get('verdict')) ?? 'ALL',
  )
  const q = useQuery({
    queryKey: ['org', o.id, 'checks', verdict, page],
    queryFn: ({ signal }) =>
      get<Page<CheckItem>>(`/api/v1/orgs/${o.id}/checks${query({ page, verdict: verdict === 'ALL' ? null : verdict })}`, signal),
    placeholderData: keepPreviousData,
    refetchInterval: page === 0 ? 5000 : false,
  })
  return (
    <>
      <PageHead scene="gate" title={t('org.checks')}>
        {t('org.checksLead')}
      </PageHead>
      <div className="mb-5">
        <Segmented
          label={t('org.verdicts')}
          value={verdict}
          onChange={(v) => {
            setVerdict(v)
            setPage(0)
          }}
          options={[{ value: 'ALL' as const, label: t('common.all') }, ...VERDICTS.map((v) => ({ value: v, label: t(`verdict.${v}`) }))]}
        />
      </div>
      <Loaded query={q}>
        {(d) =>
          d.items.length === 0 ? (
            <EmptyState title={t('org.noChecks')} />
          ) : (
            <section className="rounded-lg border border-line bg-surface">
              <Table<CheckItem>
                caption={t('org.checks')}
                rows={d.items}
                id={(c) => c.id}
                columns={[
                  {
                    key: 's',
                    head: t('org.subject'),
                    main: true,
                    cell: (c) => (
                      <span className="inline-flex flex-wrap items-center gap-2">
                        <bdi className="ltr-data">{c.subject}</bdi>
                        {c.demo && <DemoTag />}
                      </span>
                    ),
                  },
                  { key: 'k', head: t('org.kind'), cell: (c) => t(`kind.${c.kind}`) },
                  { key: 'a', head: t('billing.amount'), cell: (c) => (c.amountMad ? f.mad(c.amountMad) : '—') },
                  { key: 'v', head: t('org.verdict'), cell: (c) => <VerdictBadge verdict={c.verdict} /> },
                  { key: 'n', head: t('org.key'), cell: (c) => <bdi>{c.keyName ?? '—'}</bdi> },
                  { key: 'd', head: t('billing.date'), end: true, cell: (c) => f.dateTime(c.at) },
                ]}
              />
              <Pagination page={d.page} size={d.size} total={d.total} onChange={setPage} />
            </section>
          )
        }
      </Loaded>
    </>
  )
}

const SCOPES = ['CHECKS', 'TRANSACTIONS', 'USAGE'] as const
export function OrgKeys() {
  return <WithOrg>{(o) => <Keys o={o} />}</WithOrg>
}
function Keys({ o }: { o: Org }) {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('org.keys'))
  const key = ['org', o.id, 'keys']
  const [creating, setCreating] = useState(false)
  const [fresh, setFresh] = useState<NewKey>()
  const [now] = useState(() => Date.now())
  const q = useQuery({ queryKey: key, queryFn: ({ signal }) => get<ApiKey[]>(`/api/v1/orgs/${o.id}/keys`, signal) })
  const audit = useQuery({
    queryKey: [...key, 'audit'],
    queryFn: ({ signal }) => get<AuditView[]>(`/api/v1/orgs/${o.id}/key-audit`, signal),
  })
  const rotate = useAct((id: string) => api<NewKey>('POST', `/api/v1/orgs/${o.id}/keys/${id}/rotate`), {
    refresh: [key],
    onSuccess: setFresh,
  })
  const revoke = useAct((id: string) => api('DELETE', `/api/v1/orgs/${o.id}/keys/${id}`), { done: 'keys.revoked', refresh: [key] })
  return (
    <>
      <PageHead
        scene="vault"
        title={t('org.keys')}
        action={
          <Button variant="primary" onClick={() => setCreating(true)}>
            <Plus className="size-5" /> {t('keys.create')}
          </Button>
        }
      >
        {t('keys.lead')}
      </PageHead>
      <Loaded query={q}>
        {(all) => {
          const list = all.filter((k) => !k.simulator)
          return list.length === 0 ? (
            <EmptyState title={t('keys.none')}>{t('keys.noneDetail')}</EmptyState>
          ) : (
            <ul className="divide-y divide-line rounded-lg border border-line bg-surface">
              {list.map((k) => {
                const dead = k.revokedAt ? 'revoked' : k.expiresAt && new Date(k.expiresAt).getTime() < now ? 'expired' : null
                return (
                  <li key={k.id} className="flex flex-wrap items-center justify-between gap-4 px-5 py-4">
                    <div className="min-w-0">
                      <p className="flex flex-wrap items-center gap-2">
                        <bdi className="font-semibold">{k.name}</bdi>
                        <code className="ltr-data text-[0.9rem] text-ink-2">{k.prefix}…</code>
                        {dead && <Badge>{t(`keys.${dead}Badge`)}</Badge>}
                        {k.demo && <DemoTag />}
                      </p>
                      <p className="mt-1 text-[0.9rem] text-ink-2">{k.scopes.map((s) => t(`scope.${s}`)).join(' · ')}</p>
                      {k.allowedAddresses.length > 0 && (
                        <p className="flex items-center gap-1.5 text-[0.9rem] text-safe">
                          <ShieldCheck className="size-4 shrink-0" aria-hidden />
                          {t('keys.only', { list: k.allowedAddresses.join(', ') })}
                        </p>
                      )}
                      <p className="text-[0.9rem] text-ink-2">
                        {k.lastUsedAt ? t('keys.used', { when: f.ago(k.lastUsedAt) }) : t('keys.unused')} ·{' '}
                        {k.expiresAt ? t('keys.expires', { date: f.date(k.expiresAt) }) : t('keys.noExpiry')}
                      </p>
                    </div>
                    {!dead && (
                      <div className="flex gap-2">
                        <Confirm
                          title={t('keys.rotateTitle')}
                          action={t('keys.rotate')}
                          onConfirm={() => rotate.mutateAsync(k.id)}
                          trigger={(open) => (
                            <Button size="sm" onClick={open}>
                              {t('keys.rotate')}
                            </Button>
                          )}
                        >
                          {t('keys.rotateDetail')}
                        </Confirm>
                        <Confirm
                          title={t('keys.revokeTitle', { name: k.name })}
                          action={t('keys.revoke')}
                          onConfirm={() => revoke.mutateAsync(k.id)}
                          trigger={(open) => (
                            <Button size="sm" variant="quiet" onClick={open}>
                              {t('keys.revoke')}
                            </Button>
                          )}
                        >
                          {t('keys.revokeDetail')}
                        </Confirm>
                      </div>
                    )}
                  </li>
                )
              })}
            </ul>
          )
        }}
      </Loaded>
      <Loaded query={audit} loading={null}>
        {(a) => <AuditList title={t('keys.history')} items={a} />}
      </Loaded>
      <NewKeyForm
        orgId={o.id}
        open={creating}
        onClose={() => setCreating(false)}
        onCreated={(k) => {
          setCreating(false)
          setFresh(k)
        }}
      />
      <Dialog open={!!fresh} onClose={() => setFresh(undefined)} title={t('keys.ready')}>
        <p className="mb-4">{t('keys.readyDetail')}</p>
        {fresh && <CopyField value={fresh.secret} label={t('org.key')} />}
        <Button variant="primary" className="mt-6" onClick={() => setFresh(undefined)}>
          {t('keys.stored')}
        </Button>
      </Dialog>
    </>
  )
}
/** Addresses separated by commas or spaces. The service decides; this only catches a typing error early. */
const listed = (v: string) => v.split(/[\s,;]+/).filter(Boolean)
const ADDRESS = /^(\d{1,3}(\.\d{1,3}){3}|[0-9a-f:]*:[0-9a-f:]+)(\/\d{1,3})?$/i
function NewKeyForm({
  orgId,
  open,
  onClose,
  onCreated,
}: {
  orgId: string
  open: boolean
  onClose: () => void
  onCreated: (k: NewKey) => void
}) {
  const { t } = useTranslation()
  const act = useAct(
    (v: { name: string; scopes: string[]; expiry: string; addresses: string }) =>
      api<NewKey>('POST', `/api/v1/orgs/${orgId}/keys`, {
        body: {
          name: v.name,
          scopes: v.scopes,
          expiresInDays: v.expiry === 'NEVER' ? null : Number(v.expiry),
          allowedAddresses: listed(v.addresses),
        },
      }),
    {
      refresh: [['org', orgId, 'keys']],
      onSuccess: (k) => {
        form.reset()
        onCreated(k)
      },
    },
  )
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({
      name: text('KeyRequest', 'name'),
      scopes: z.array(z.string()).min(1, issue('keys.scopeNeeded')),
      expiry: z.string(),
      addresses: z
        .string()
        .refine((v) => listed(v).length <= 10 && listed(v).every((a) => ADDRESS.test(a)), issue('validation.invalidAddress')),
    }),
    defaults: { name: '', scopes: ['CHECKS', 'TRANSACTIONS'], expiry: '90', addresses: '' },
    submit: act.mutateAsync,
  })
  const { errors } = form.formState
  const scopes = form.watch('scopes')
  return (
    <Dialog open={open} onClose={onClose} title={t('keys.create')}>
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <Field label={t('keys.name')} hint={t('keys.nameHint')} error={errors.name}>
          {(a) => <Input {...a} {...form.register('name')} />}
        </Field>
        <fieldset className="space-y-3">
          <legend className="mb-2 font-semibold">{t('keys.scopes')}</legend>
          {SCOPES.map((s) => (
            <Checkbox
              key={s}
              checked={scopes.includes(s)}
              onChange={(on) => form.setValue('scopes', on ? [...scopes, s] : scopes.filter((x) => x !== s), { shouldValidate: true })}
            >
              {t(`scope.${s}`)}
            </Checkbox>
          ))}
          {errors.scopes && <FormError message={errors.scopes.message} />}
        </fieldset>
        <Field label={t('keys.expiry')}>
          {({ id }) => (
            <Select
              id={id}
              value={form.watch('expiry')}
              onChange={(v) => form.setValue('expiry', v)}
              options={[
                ...['30', '90', '365'].map((d) => ({ value: d, label: t('radar.days', { count: Number(d) }) })),
                { value: 'NEVER', label: t('keys.noExpiry') },
              ]}
            />
          )}
        </Field>
        <Field label={t('keys.addresses')} hint={t('keys.addressesHint')} error={errors.addresses}>
          {(a) => (
            <Input {...a} {...form.register('addresses')} dir="ltr" placeholder="196.200.10.0/24" autoComplete="off" spellCheck={false} />
          )}
        </Field>
        <FormError message={errors.root?.message} />
        <Button type="submit" variant="primary" loading={pending}>
          {t('keys.create')}
        </Button>
      </form>
    </Dialog>
  )
}
function AuditList({ title, items }: { title: string; items: AuditView[] }) {
  const { t } = useTranslation()
  const f = useFormat()
  if (!items.length) return null
  return (
    <Panel title={title} flush className="mt-5">
      <ul className="divide-y divide-line">
        {items.slice(0, 20).map((a, i) => (
          <li key={i} className="flex flex-wrap justify-between gap-x-5 gap-y-1 px-5 py-2.5 text-[0.92rem]">
            <span>
              {t(`audit.${a.action}`)} <bdi className="text-ink-2">{a.detail}</bdi>
            </span>
            <span className="text-ink-2">
              <bdi>{a.actor}</bdi> · {f.dateTime(a.at)}
            </span>
          </li>
        ))}
      </ul>
    </Panel>
  )
}

export function OrgTeam() {
  return <WithOrg>{(o) => <Team o={o} />}</WithOrg>
}
function Team({ o }: { o: Org }) {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('org.team'))
  const me = useMe()!
  const manager = o.role === 'OWNER' || o.role === 'ADMIN'
  const key = ['org', o.id, 'team']
  const [inviting, setInviting] = useState(false)
  const members = useQuery({
    queryKey: [...key, 'members'],
    queryFn: ({ signal }) => get<Member[]>(`/api/v1/orgs/${o.id}/members`, signal),
  })
  const invites = useQuery({
    queryKey: [...key, 'invites'],
    queryFn: ({ signal }) => get<Invitation[]>(`/api/v1/orgs/${o.id}/invitations`, signal),
    enabled: manager,
  })
  const audit = useQuery({
    queryKey: [...key, 'audit'],
    queryFn: ({ signal }) => get<AuditView[]>(`/api/v1/orgs/${o.id}/audit`, signal),
    enabled: manager,
  })
  const navigate = useNavigate()
  const role = useAct((v: { id: string; role: Role }) => api('PUT', `/api/v1/orgs/${o.id}/members/${v.id}`, { body: { role: v.role } }), {
    done: 'common.saved',
    refresh: [key, SESSION],
  })
  const remove = useAct((id: string) => api('DELETE', `/api/v1/orgs/${o.id}/members/${id}`), {
    refresh: [key, SESSION],
    onSuccess: (_, id) => id === me.user.id && navigate('/check'),
  })
  const revoke = useAct((id: string) => api('DELETE', `/api/v1/orgs/${o.id}/invitations/${id}`), { done: 'invite.revoked', refresh: [key] })
  const grantable = o.role === 'OWNER' ? ROLES : ROLES.filter((r) => r !== 'OWNER')
  return (
    <>
      <PageHead
        scene="team"
        title={t('org.team')}
        action={
          manager && (
            <Button variant="primary" onClick={() => setInviting(true)}>
              <UserPlus className="size-5" /> {t('team.invite')}
            </Button>
          )
        }
      >
        {t('family.seats', { used: o.members, seats: o.seats })}
      </PageHead>
      <Loaded query={members}>
        {(list) => (
          <ul className="divide-y divide-line rounded-lg border border-line bg-surface">
            {list.map((m) => {
              const self = m.userId === me.user.id
              const editable = manager && !self && (o.role === 'OWNER' || m.role !== 'OWNER')
              return (
                <li key={m.userId} className="flex flex-wrap items-center justify-between gap-3 px-5 py-3">
                  <Figure id={m.userId} className="h-12 shrink-0" />
                  <span className="min-w-0 flex-1 basis-48">
                    <bdi className="font-semibold">{m.name}</bdi> {self && <Badge>{t('team.you')}</Badge>}
                    <bdi className="ltr-data block text-[0.9rem] text-ink-2 rtl:text-end">{m.email}</bdi>
                  </span>
                  <span className="flex items-center gap-2">
                    {editable ? (
                      <Select<Role>
                        label={t('team.role')}
                        value={m.role}
                        onChange={(r) => role.mutate({ id: m.userId, role: r })}
                        className="w-40"
                        options={grantable.map((r) => ({ value: r, label: t(`role.${r}`) }))}
                      />
                    ) : (
                      <span className="px-2">{t(`role.${m.role}`)}</span>
                    )}
                    {(editable || self) && (
                      <Confirm
                        title={t(self ? 'team.leaveTitle' : 'family.removeTitle', { name: self ? o.name : m.name })}
                        action={t(self ? 'family.leave' : 'common.remove')}
                        onConfirm={() => remove.mutateAsync(m.userId)}
                        trigger={(open) => (
                          <Button size="sm" variant="quiet" onClick={open}>
                            {t(self ? 'family.leave' : 'common.remove')}
                          </Button>
                        )}
                      >
                        {t('team.removeDetail')}
                      </Confirm>
                    )}
                  </span>
                </li>
              )
            })}
            {invites.data?.map((i) => (
              <li key={i.id} className="flex flex-wrap items-center justify-between gap-3 px-5 py-3">
                <span>
                  <bdi className="ltr-data">{i.email}</bdi> · {t(`role.${i.role}`)}
                  <span className="block text-[0.9rem] text-ink-2">{t('invite.pending', { date: f.date(i.expiresAt) })}</span>
                </span>
                <Button size="sm" variant="quiet" onClick={() => revoke.mutate(i.id)}>
                  {t('invite.revoke')}
                </Button>
              </li>
            ))}
          </ul>
        )}
      </Loaded>
      <details className="mt-5 rounded-lg border border-line bg-surface px-5 py-3.5">
        <summary className="font-semibold">{t('team.rolesTitle')}</summary>
        <dl className="mt-3 space-y-2 border-t border-line pt-3">
          {ROLES.map((r) => (
            <div key={r} className="grid gap-x-4 sm:grid-cols-[9rem_1fr]">
              <dt className="font-medium">{t(`role.${r}`)}</dt>
              <dd className="text-ink-2">{t(`role.${r}.detail`)}</dd>
            </div>
          ))}
        </dl>
      </details>
      {audit.data && <AuditList title={t('team.history')} items={audit.data} />}
      <InviteMember o={o} roles={grantable} open={inviting} onClose={() => setInviting(false)} />
    </>
  )
}
function InviteMember({ o, roles, open, onClose }: { o: Org; roles: Role[]; open: boolean; onClose: () => void }) {
  const { t } = useTranslation()
  const act = useAct((v: object) => api('POST', `/api/v1/orgs/${o.id}/invitations`, { body: v }), {
    done: 'invite.sent',
    refresh: [['org', o.id, 'team']],
    onSuccess: () => {
      form.reset()
      onClose()
    },
  })
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({ email: text('OrgInviteRequest', 'email'), role: z.enum(['OWNER', 'ADMIN', 'ANALYST', 'DEVELOPER', 'VIEWER']) }),
    defaults: { email: '', role: 'ANALYST' },
    submit: act.mutateAsync,
  })
  const { errors } = form.formState
  const role = form.watch('role')
  return (
    <Dialog open={open} onClose={onClose} title={t('team.invite')}>
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <Field label={t('auth.email')} error={errors.email}>
          {(a) => <Input {...a} {...form.register('email')} type="email" dir="ltr" className="rtl:text-end" />}
        </Field>
        <Field label={t('team.role')} hint={t(`role.${role}.detail`)}>
          {({ id }) => (
            <Select<Role>
              id={id}
              value={role}
              onChange={(r) => form.setValue('role', r)}
              options={roles.map((r) => ({ value: r, label: t(`role.${r}`) }))}
            />
          )}
        </Field>
        <FormError message={errors.root?.message} />
        <Button type="submit" variant="primary" loading={pending}>
          {t('invite.send')}
        </Button>
      </form>
    </Dialog>
  )
}

export function OrgBilling() {
  const { t } = useTranslation()
  useTitle(t('org.billing'))
  return (
    <WithOrg>
      {(o) => (
        <>
          <PageHead scene="coins" title={t('org.billing')} />
          <BillingPanel orgId={o.id} canPay={o.role === 'OWNER'} />
        </>
      )}
    </WithOrg>
  )
}
export function OrgSettings() {
  return <WithOrg>{(o) => <SettingsForm key={o.id} o={o} />}</WithOrg>
}
function SettingsForm({ o }: { o: Org }) {
  const { t } = useTranslation()
  useTitle(t('org.settings'))
  const act = useAct((v: object) => api('PUT', `/api/v1/orgs/${o.id}`, { body: v }), { done: 'common.saved', refresh: [SESSION] })
  const { form, onSubmit, pending } = useOrgForm(act.mutateAsync, o)
  return (
    <>
      <PageHead scene="settings" title={t('org.settings')} />
      <div className="grid items-start gap-5 xl:grid-cols-2">
        <Panel title={t('org.identity')}>
          <form onSubmit={onSubmit} noValidate className="space-y-5">
            <OrgFields form={form} />
            <Button type="submit" variant="primary" loading={pending}>
              {t('common.save')}
            </Button>
          </form>
        </Panel>
        <Panel title={t('org.id')} detail={t('org.idNote')}>
          <CopyField value={o.id} label={t('org.id')} />
        </Panel>
      </div>
    </>
  )
}
