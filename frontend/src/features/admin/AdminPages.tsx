import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { useDeferredValue, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useParams } from 'react-router'
import { z } from 'zod'
import {
  Badge,
  Button,
  Card,
  Confirm,
  DemoTag,
  Dialog,
  EmptyState,
  Field,
  FormError,
  Input,
  Loaded,
  Note,
  PageHead,
  Pagination,
  Panel,
  Segmented,
  Select,
  Table,
  TextLink,
  Textarea,
} from '@/design/ui'
import { useAct } from '@/lib/act'
import {
  api,
  get,
  query,
  type AdminOrg,
  type AdminSubmission,
  type AdminUser,
  type AiHealth,
  type AiSaving,
  type CampaignDetail,
  type CampaignSummary,
  type DisputeItem,
  type HistoryItem,
  type IndicatorResult,
  type Page,
  type Queue,
  type ReportItem,
  type Risk,
} from '@/lib/api'
import { useFormat } from '@/lib/format'
import { limit, text, useApiForm } from '@/lib/forms'
import { useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'
import { CATEGORIES } from '../check/kinds'
import { RiskBadge, Verdict } from '../check/Verdict'
import { CampaignFacts } from '../radar/CampaignPage'
import { CampaignRow, CampaignStatus } from '../radar/RadarPage'

const A = '/api/v1/admin'
const KEY = ['admin']

/** Every moderation decision asks for a written reason; it is kept in the audit log. */
export function Decide({
  open,
  onClose,
  title,
  detail,
  action,
  danger,
  onConfirm,
}: {
  open: boolean
  onClose: () => void
  title: string
  detail?: string
  action: string
  danger?: boolean
  onConfirm: (note: string) => Promise<unknown>
}) {
  const { t } = useTranslation()
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({ note: text('ModerationRequest', 'note') }),
    defaults: { note: '' },
    submit: (v) => onConfirm(v.note),
    onSuccess: () => {
      form.reset()
      onClose()
    },
  })
  const { errors } = form.formState
  return (
    <Dialog open={open} onClose={onClose} title={title}>
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        {detail && <p className="text-ink-2">{detail}</p>}
        <Field
          label={t('admin.note')}
          hint={t('admin.noteHint')}
          error={errors.note}
          count={{ value: form.watch('note').length, max: limit('ModerationRequest', 'note') }}
        >
          {(a) => <Textarea {...a} {...form.register('note')} />}
        </Field>
        <FormError message={errors.root?.message} />
        <Button type="submit" variant={danger ? 'danger' : 'primary'} loading={pending}>
          {action}
        </Button>
      </form>
    </Dialog>
  )
}
function SearchBox({ value, onChange, label }: { value: string; onChange: (v: string) => void; label: string }) {
  return (
    <div className="relative w-full sm:w-80">
      <Search className="pointer-events-none absolute inset-y-0 start-3 my-auto size-4.5 text-ink-2" aria-hidden />
      <Input
        type="search"
        maxLength={80}
        aria-label={label}
        placeholder={label}
        className="ps-10"
        value={value}
        onChange={(e) => onChange(e.target.value)}
      />
    </div>
  )
}

type Status = CampaignSummary['status']
export function AdminCampaigns() {
  const { t } = useTranslation()
  useTitle(t('admin.campaigns'))
  const f = useFormat()
  const [status, setStatus] = useState<Status>('CANDIDATE')
  const [page, setPage] = useState(0)
  const queue = useQuery({
    queryKey: [...KEY, 'queue'],
    queryFn: ({ signal }) => get<Queue>(`${A}/queue`, signal),
    refetchInterval: 30_000,
  })
  const list = useQuery({
    queryKey: [...KEY, 'campaigns', status, page],
    queryFn: ({ signal }) => get<Page<CampaignSummary>>(`${A}/campaigns${query({ status, page })}`, signal),
    placeholderData: keepPreviousData,
  })
  return (
    <>
      <PageHead scene="board" title={t('admin.campaigns')}>
        {queue.data &&
          t('admin.queueLine', {
            candidates: f.number(queue.data.candidates),
            disputes: f.number(queue.data.disputes),
            reports: f.number(queue.data.reports24h),
          })}
      </PageHead>
      <Segmented<Status>
        label={t('billing.status')}
        value={status}
        onChange={(s) => {
          setStatus(s)
          setPage(0)
        }}
        options={(['CANDIDATE', 'VERIFIED', 'REJECTED'] as const).map((s) => ({ value: s, label: t(`campaignStatus.${s}`) }))}
      />
      <div className="mt-4">
        <Loaded query={list}>
          {(d) =>
            d.items.length === 0 ? (
              <EmptyState title={t(status === 'CANDIDATE' ? 'admin.noCandidates' : 'radar.noCampaign')} />
            ) : (
              <section className="rounded-lg border border-line bg-surface">
                <ul className="divide-y divide-line">
                  {d.items.map((c) => (
                    <CampaignRow key={c.id} c={c} to={`/admin/campaigns/${c.id}`} />
                  ))}
                </ul>
                <Pagination page={d.page} size={d.size} total={d.total} onChange={setPage} />
              </section>
            )
          }
        </Loaded>
      </div>
    </>
  )
}
export function AdminCampaign() {
  const { id } = useParams()
  const { t } = useTranslation()
  const q = useQuery({ queryKey: [...KEY, 'campaign', id], queryFn: ({ signal }) => get<CampaignDetail>(`${A}/campaigns/${id}`, signal) })
  useTitle(q.data?.campaign.name)
  return (
    <>
      <TextLink to="/admin">{t('admin.campaigns')}</TextLink>
      <Loaded query={q}>{(d) => <Review d={d} />}</Loaded>
    </>
  )
}
function Review({ d }: { d: CampaignDetail }) {
  const { t } = useTranslation()
  const f = useFormat()
  const c = d.campaign
  const [deciding, setDeciding] = useState<Status>()
  const [editing, setEditing] = useState(false)
  const decide = useAct(
    (v: { status: Status; note: string }) => api('POST', `${A}/campaigns/${c.id}/status/${v.status}`, { body: { note: v.note } }),
    { done: 'common.saved', refresh: [KEY, ['public']] },
  )
  return (
    <>
      <div className="mt-4 flex flex-wrap gap-2">
        <CampaignStatus status={c.status} />
        <Badge>{t(`category.${c.category}`)}</Badge>
        {c.demo && <DemoTag />}
      </div>
      <h1 tabIndex={-1} className="mt-3">
        <bdi>{c.name}</bdi>
      </h1>
      {d.description && (
        <p className="mt-2" dir="auto">
          {d.description}
        </p>
      )}
      <CampaignFacts d={d} />
      <div className="mt-6 actions">
        {c.status !== 'VERIFIED' && (
          <Button variant="primary" onClick={() => setDeciding('VERIFIED')}>
            {t('admin.verify')}
          </Button>
        )}
        {c.status !== 'REJECTED' && (
          <Button variant="danger" onClick={() => setDeciding('REJECTED')}>
            {t('admin.reject')}
          </Button>
        )}
        {c.status !== 'CANDIDATE' && <Button onClick={() => setDeciding('CANDIDATE')}>{t('admin.reopen')}</Button>}
        <Button variant="quiet" onClick={() => setEditing(true)}>
          {t('admin.edit')}
        </Button>
      </div>
      {d.sample && (
        <Panel title={t('campaign.sample')} className="mt-5">
          <blockquote dir="auto" className="[overflow-wrap:anywhere]">
            {d.sample}
          </blockquote>
        </Panel>
      )}
      {d.indicators.length > 0 && (
        <Panel title={t('campaign.indicators')} flush className="mt-5">
          <ul className="divide-y divide-line">
            {d.indicators.map((i) => (
              <li key={i.id} className="flex flex-wrap justify-between gap-3 px-5 py-2.5">
                <bdi className="ltr-data font-medium">{i.display}</bdi>
                <span className="text-ink-2">{t('indicator.known', { count: i.independentReporters })}</span>
              </li>
            ))}
          </ul>
        </Panel>
      )}
      <Panel title={t('admin.linked')} flush className="mt-5">
        <Reports campaignId={c.id} />
      </Panel>
      {d.history.length > 0 && (
        <Panel title={t('campaign.history')} className="mt-5">
          <ul className="space-y-2">
            {d.history.map((h, i) => (
              <li key={i} className="text-[0.95rem]">
                <span className="font-medium">{t(`moderation.${h.action}`, { defaultValue: h.action })}</span>{' '}
                <span className="text-ink-2">
                  <bdi>{h.actor}</bdi> · {f.dateTime(h.at)}
                </span>
                {h.note && (
                  <bdi className="block" dir="auto">
                    {h.note}
                  </bdi>
                )}
              </li>
            ))}
          </ul>
        </Panel>
      )}
      <Decide
        open={!!deciding}
        onClose={() => setDeciding(undefined)}
        danger={deciding === 'REJECTED'}
        title={t(`admin.${deciding ?? 'VERIFIED'}.title`)}
        detail={t(`admin.${deciding ?? 'VERIFIED'}.detail`)}
        action={t(deciding === 'REJECTED' ? 'admin.reject' : deciding === 'CANDIDATE' ? 'admin.reopen' : 'admin.verify')}
        onConfirm={(note) => decide.mutateAsync({ status: deciding!, note })}
      />
      <Edit d={d} open={editing} onClose={() => setEditing(false)} />
    </>
  )
}
function Edit({ d, open, onClose }: { d: CampaignDetail; open: boolean; onClose: () => void }) {
  const { t } = useTranslation()
  const act = useAct((v: object) => api('PUT', `${A}/campaigns/${d.campaign.id}`, { body: v }), {
    done: 'common.saved',
    refresh: [KEY, ['public']],
    onSuccess: onClose,
  })
  const { form, onSubmit, pending } = useApiForm({
    schema: z.object({
      name: text('CampaignEditRequest', 'name'),
      description: text('CampaignEditRequest', 'description'),
      category: z.string(),
    }),
    defaults: { name: d.campaign.name, description: d.description ?? '', category: d.campaign.category as string },
    submit: act.mutateAsync,
  })
  const { errors } = form.formState
  return (
    <Dialog open={open} onClose={onClose} title={t('admin.edit')}>
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <Field
          label={t('admin.name')}
          error={errors.name}
          count={{ value: form.watch('name').length, max: limit('CampaignEditRequest', 'name') }}
        >
          {(a) => <Input {...a} {...form.register('name')} dir="auto" />}
        </Field>
        <Field label={t('radar.category')}>
          {({ id }) => (
            <Select
              id={id}
              value={form.watch('category')}
              onChange={(v) => form.setValue('category', v)}
              options={CATEGORIES.map((c) => ({ value: c as string, label: t(`category.${c}`) }))}
            />
          )}
        </Field>
        <Field
          label={t('admin.description')}
          error={errors.description}
          count={{ value: form.watch('description').length, max: limit('CampaignEditRequest', 'description') }}
        >
          {(a) => <Textarea {...a} {...form.register('description')} />}
        </Field>
        <FormError message={errors.root?.message} />
        <Button type="submit" variant="primary" loading={pending}>
          {t('common.save')}
        </Button>
      </form>
    </Dialog>
  )
}

export function AdminReports() {
  const { t } = useTranslation()
  useTitle(t('admin.reports'))
  const [unlinked, setUnlinked] = useState<'all' | 'unlinked'>('all')
  return (
    <>
      <PageHead scene="mail" title={t('admin.reports')}>
        {t('admin.reportsLead')}
      </PageHead>
      <Segmented
        label={t('admin.reports')}
        value={unlinked}
        onChange={setUnlinked}
        options={[
          { value: 'all', label: t('common.all') },
          { value: 'unlinked', label: t('admin.unlinked') },
        ]}
      />
      <div className="mt-4 rounded-lg border border-line bg-surface">
        <Reports key={unlinked} unlinked={unlinked === 'unlinked'} />
      </div>
    </>
  )
}
function Reports({ campaignId, unlinked }: { campaignId?: string; unlinked?: boolean }) {
  const { t } = useTranslation()
  const f = useFormat()
  const [page, setPage] = useState(0)
  const [rejecting, setRejecting] = useState<string>()
  const [reading, setReading] = useState<string>()
  const q = useQuery({
    queryKey: [...KEY, 'reports', campaignId, unlinked, page],
    queryFn: ({ signal }) => get<Page<ReportItem>>(`${A}/reports${query({ campaignId, unlinked, page })}`, signal),
    placeholderData: keepPreviousData,
  })
  const reject = useAct((note: string) => api('POST', `${A}/reports/${rejecting}/reject`, { body: { note } }), {
    done: 'common.saved',
    refresh: [KEY, ['public']],
  })
  return (
    <>
      <Loaded query={q}>
        {(d) =>
          d.items.length === 0 ? (
            <EmptyState bare title={t('admin.noReports')} />
          ) : (
            <>
              <ul className="divide-y divide-line">
                {d.items.map((r) => (
                  <li key={r.id} className="px-5 py-4">
                    <div className="flex flex-wrap items-center gap-2 text-[0.88rem] text-ink-2">
                      <RiskBadge risk={r.risk as Risk} />
                      <span className="max-sm:basis-full">
                        {[t(`category.${r.category}`), f.ago(r.at), r.region && t(`region.${r.region}`)].filter(Boolean).join(' · ')}
                      </span>
                      {r.linkedBy && (
                        <Badge tone={r.linkedBy === 'MEANING' ? 'warn' : 'neutral'}>{t(`admin.linkedBy.${r.linkedBy}`)}</Badge>
                      )}
                      {r.demo && <DemoTag />}
                      {r.status === 'REJECTED' && <Badge>{t('campaignStatus.REJECTED')}</Badge>}
                    </div>
                    <p dir="auto" className="mt-2 [overflow-wrap:anywhere]">
                      {r.text}
                    </p>
                    <div className="mt-2 flex flex-wrap items-center gap-2">
                      {!campaignId && r.campaignId && (
                        <TextLink to={`/admin/campaigns/${r.campaignId}`} className="me-2">
                          <bdi>{r.campaignName}</bdi>
                        </TextLink>
                      )}
                      {!r.demo && (
                        <Button size="sm" variant="quiet" onClick={() => setReading(r.id)}>
                          {t('admin.analysis')}
                        </Button>
                      )}
                      {r.status !== 'REJECTED' && (
                        <Button size="sm" variant="quiet" onClick={() => setRejecting(r.id)}>
                          {t('admin.rejectReport')}
                        </Button>
                      )}
                    </div>
                  </li>
                ))}
              </ul>
              <Pagination page={d.page} size={d.size} total={d.total} onChange={setPage} />
            </>
          )
        }
      </Loaded>
      <Decide
        open={!!rejecting}
        onClose={() => setRejecting(undefined)}
        danger
        title={t('admin.rejectReportTitle')}
        detail={t('admin.rejectReportDetail')}
        action={t('admin.reject')}
        onConfirm={reject.mutateAsync}
      />
      <Dialog open={!!reading} onClose={() => setReading(undefined)} title={t('admin.analysis')} wide>
        {reading && <Analysis id={reading} />}
      </Dialog>
    </>
  )
}
function Analysis({ id }: { id: string }) {
  const { t } = useTranslation()
  const q = useQuery({
    queryKey: [...KEY, 'submission', id],
    queryFn: ({ signal }) => get<AdminSubmission>(`${A}/submissions/${id}`, signal),
  })
  return (
    <Loaded query={q}>
      {(s) => (
        <>
          <blockquote dir="auto" className="mb-5 rounded-md bg-sunken px-4 py-3 [overflow-wrap:anywhere]">
            {s.redacted}
          </blockquote>
          {s.analysis && (
            <>
              <Verdict analysis={s.analysis} />
              <p className="mt-5 text-[0.9rem] text-ink-2">
                {t(`aiMode.${s.analysis.mode}`)}{' '}
                {s.analysis.model && (
                  <span className="ltr-data">
                    {s.analysis.model} · {s.analysis.promptVersion}
                  </span>
                )}
              </p>
            </>
          )}
        </>
      )}
    </Loaded>
  )
}

export function AdminDisputes() {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('admin.disputes'))
  const [open, setOpen] = useState<{ id: string; decision: 'accept' | 'reject' }>()
  const q = useQuery({ queryKey: [...KEY, 'disputes'], queryFn: ({ signal }) => get<DisputeItem[]>(`${A}/disputes`, signal) })
  const decide = useAct((note: string) => api('POST', `${A}/disputes/${open!.id}/${open!.decision}`, { body: { note } }), {
    done: 'common.saved',
    refresh: [KEY, ['public']],
  })
  return (
    <>
      <PageHead scene="scales" title={t('admin.disputes')}>
        {t('admin.disputesLead')}
      </PageHead>
      <Loaded query={q}>
        {(d) =>
          d.length === 0 ? (
            <EmptyState title={t('admin.noDisputes')} />
          ) : (
            <ul className="space-y-4">
              {d.map((x) => (
                <li key={x.id}>
                  <Card>
                    <div className="flex flex-wrap items-center gap-3">
                      <bdi className="ltr-data font-semibold">{x.indicator.display}</bdi>
                      <span className="text-[0.9rem] text-ink-2">
                        {t('indicator.known', { count: x.indicator.independentReporters })} · {f.ago(x.at)}
                      </span>
                      {x.demo && <DemoTag />}
                    </div>
                    <p className="mt-2" dir="auto">
                      {x.reason}
                    </p>
                    <div className="mt-4 flex gap-3">
                      <Button onClick={() => setOpen({ id: x.id, decision: 'accept' })}>{t('admin.clear')}</Button>
                      <Button variant="quiet" onClick={() => setOpen({ id: x.id, decision: 'reject' })}>
                        {t('admin.keep')}
                      </Button>
                    </div>
                  </Card>
                </li>
              ))}
            </ul>
          )
        }
      </Loaded>
      <Decide
        open={!!open}
        onClose={() => setOpen(undefined)}
        title={t(open?.decision === 'reject' ? 'admin.keep' : 'admin.clear')}
        detail={t(open?.decision === 'reject' ? 'admin.keepDetail' : 'admin.clearDetail')}
        action={t(open?.decision === 'reject' ? 'admin.keep' : 'admin.clear')}
        onConfirm={decide.mutateAsync}
      />
    </>
  )
}

export function AdminIndicators() {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('admin.indicators'))
  const [q0, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [open, setOpen] = useState<{ i: IndicatorResult; status: IndicatorResult['status'] }>()
  const q = useDeferredValue(q0.trim())
  const list = useQuery({
    queryKey: [...KEY, 'indicators', q, page],
    queryFn: ({ signal }) => get<Page<IndicatorResult>>(`${A}/indicators${query({ q, page })}`, signal),
    placeholderData: keepPreviousData,
  })
  const set = useAct((note: string) => api('POST', `${A}/indicators/${open!.i.id}/status/${open!.status}`, { body: { note } }), {
    done: 'common.saved',
    refresh: [KEY, ['public']],
  })
  return (
    <>
      <PageHead scene="trace" title={t('admin.indicators')}>
        {t('admin.indicatorsLead')}
      </PageHead>
      <SearchBox
        value={q0}
        onChange={(v) => {
          setQ(v)
          setPage(0)
        }}
        label={t('common.search')}
      />
      <div className="mt-4">
        <Loaded query={list}>
          {(d) =>
            d.items.length === 0 ? (
              <EmptyState title={t('admin.noIndicators')} />
            ) : (
              <section className="rounded-lg border border-line bg-surface">
                <Table<IndicatorResult>
                  caption={t('admin.indicators')}
                  rows={d.items}
                  id={(i) => i.id}
                  columns={[
                    { key: 'd', head: t('org.subject'), main: true, cell: (i) => <bdi className="ltr-data">{i.display}</bdi> },
                    { key: 't', head: t('org.kind'), cell: (i) => t(`kind.${i.type}`) },
                    { key: 'r', head: t('admin.people_'), cell: (i) => f.number(i.independentReporters) },
                    { key: 'p', head: t('admin.reputation'), cell: (i) => f.percent(i.reputation) },
                    {
                      key: 's',
                      head: t('billing.status'),
                      end: true,
                      cell: (i) => (
                        <Select
                          label={t('billing.status')}
                          value={i.status}
                          onChange={(status) => setOpen({ i, status })}
                          className="w-40"
                          options={(['REPORTED', 'CONFIRMED', 'CLEARED'] as const).map((s) => ({ value: s, label: t(`indicator.${s}`) }))}
                        />
                      ),
                    },
                  ]}
                />
                <Pagination page={d.page} size={d.size} total={d.total} onChange={setPage} />
              </section>
            )
          }
        </Loaded>
      </div>
      <Decide
        open={!!open}
        onClose={() => setOpen(undefined)}
        title={t('admin.setStatus', { name: open?.i.display ?? '', status: t(`indicator.${open?.status ?? 'REPORTED'}`) })}
        action={t('common.confirm')}
        onConfirm={set.mutateAsync}
      />
    </>
  )
}

export function AdminAudit() {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('admin.audit'))
  const q = useQuery({ queryKey: [...KEY, 'audit'], queryFn: ({ signal }) => get<HistoryItem[]>(`${A}/audit`, signal) })
  return (
    <>
      <PageHead scene="book" title={t('admin.audit')}>
        {t('admin.auditLead')}
      </PageHead>
      <Loaded query={q}>
        {(d) =>
          d.length === 0 ? (
            <EmptyState title={t('admin.noAudit')} />
          ) : (
            <section className="rounded-lg border border-line bg-surface">
              <Table<HistoryItem>
                caption={t('admin.audit')}
                rows={d}
                id={(h) => `${h.at}${h.targetId}${h.action}`}
                columns={[
                  {
                    key: 'a',
                    head: t('admin.action'),
                    main: true,
                    cell: (h) =>
                      `${t(`moderation.${h.action}`, { defaultValue: h.action })} · ${t(`target.${h.targetType}`, { defaultValue: h.targetType })}`,
                  },
                  { key: 'n', head: t('admin.note'), cell: (h) => <bdi dir="auto">{h.note || '—'}</bdi> },
                  { key: 'w', head: t('admin.by'), cell: (h) => <bdi>{h.actor}</bdi> },
                  { key: 'd', head: t('billing.date'), end: true, cell: (h) => f.dateTime(h.at) },
                ]}
              />
            </section>
          )
        }
      </Loaded>
    </>
  )
}

export function AdminPeople() {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('admin.people'))
  const me = useMe()!
  const [q0, setQ] = useState('')
  const [page, setPage] = useState(0)
  const q = useDeferredValue(q0.trim())
  const users = useQuery({
    queryKey: [...KEY, 'users', q, page],
    queryFn: ({ signal }) => get<Page<AdminUser>>(`${A}/users${query({ q, page })}`, signal),
    placeholderData: keepPreviousData,
  })
  const orgs = useQuery({ queryKey: [...KEY, 'orgs'], queryFn: ({ signal }) => get<AdminOrg[]>(`${A}/organizations`, signal) })
  const status = useAct((v: { id: string; status: string }) => api('PUT', `${A}/users/${v.id}/status`, { body: { status: v.status } }), {
    done: 'common.saved',
    refresh: [KEY],
  })
  const drop = useAct((id: string) => api('DELETE', `${A}/organizations/${id}`), { done: 'common.saved', refresh: [KEY] })
  return (
    <>
      <PageHead scene="team" title={t('admin.people')} />
      <SearchBox
        value={q0}
        onChange={(v) => {
          setQ(v)
          setPage(0)
        }}
        label={t('common.search')}
      />
      <div className="mt-4">
        <Loaded query={users}>
          {(d) =>
            d.items.length === 0 ? (
              <EmptyState title={t('admin.noPeople')} />
            ) : (
              <section className="rounded-lg border border-line bg-surface">
                <Table<AdminUser>
                  caption={t('admin.people')}
                  rows={d.items}
                  id={(u) => u.id}
                  columns={[
                    {
                      key: 'n',
                      head: t('auth.name'),
                      main: true,
                      cell: (u) => (
                        <span>
                          <span className="flex flex-wrap items-center gap-2">
                            <bdi>{u.name}</bdi>
                            {u.demo && <DemoTag />}
                          </span>
                          <bdi className="ltr-data block text-[0.88rem] text-ink-2">{u.email}</bdi>
                        </span>
                      ),
                    },
                    { key: 'r', head: t('team.role'), cell: (u) => t(`userRole.${u.role}`) },
                    { key: 'd', head: t('admin.joined'), cell: (u) => f.date(u.createdAt) },
                    {
                      key: 's',
                      head: t('billing.status'),
                      cell: (u) => (
                        <Badge tone={u.status === 'ACTIVE' ? 'safe' : 'danger'}>
                          {t(u.emailVerified ? `userStatus.${u.status}` : 'userStatus.UNVERIFIED')}
                        </Badge>
                      ),
                    },
                    {
                      key: 'a',
                      head: t('admin.action'),
                      end: true,
                      cell: (u) =>
                        u.id === me.user.id ? (
                          '—'
                        ) : u.status === 'ACTIVE' ? (
                          <Confirm
                            title={t('admin.suspendTitle', { name: u.name })}
                            action={t('admin.suspend')}
                            onConfirm={() => status.mutateAsync({ id: u.id, status: 'SUSPENDED' })}
                            trigger={(open) => (
                              <Button size="sm" variant="quiet" onClick={open}>
                                {t('admin.suspend')}
                              </Button>
                            )}
                          >
                            {t('admin.suspendDetail')}
                          </Confirm>
                        ) : (
                          <Button size="sm" onClick={() => status.mutate({ id: u.id, status: 'ACTIVE' })}>
                            {t('admin.restore')}
                          </Button>
                        ),
                    },
                  ]}
                />
                <Pagination page={d.page} size={d.size} total={d.total} onChange={setPage} />
              </section>
            )
          }
        </Loaded>
      </div>
      <Panel title={t('admin.organizations')} flush className="mt-5">
        <Loaded query={orgs}>
          {(d) => (
            <Table<AdminOrg>
              caption={t('admin.organizations')}
              rows={d}
              id={(o) => o.id}
              columns={[
                {
                  key: 'n',
                  head: t('org.name'),
                  main: true,
                  cell: (o) => (
                    <span className="inline-flex items-center gap-2">
                      <bdi>{o.name}</bdi>
                      {o.demo && <DemoTag />}
                    </span>
                  ),
                },
                { key: 's', head: t('org.sector'), cell: (o) => t(`sector.${o.sector}`) },
                { key: 'p', head: t('admin.plan'), cell: (o) => t(`plan.${o.plan}`) },
                { key: 'm', head: t('family.members'), cell: (o) => f.number(o.members) },
                {
                  key: 'a',
                  head: t('admin.action'),
                  end: true,
                  cell: (o) =>
                    o.demo ? (
                      '—'
                    ) : (
                      <Confirm
                        title={t('admin.deleteOrgTitle', { name: o.name })}
                        action={t('common.delete')}
                        onConfirm={() => drop.mutateAsync(o.id)}
                        trigger={(open) => (
                          <Button size="sm" variant="quiet" onClick={open}>
                            {t('common.delete')}
                          </Button>
                        )}
                      >
                        {t('admin.deleteOrgDetail')}
                      </Confirm>
                    ),
                },
              ]}
            />
          )}
        </Loaded>
      </Panel>
    </>
  )
}

interface Service {
  service: string
  status: string
  latencyMs: number
}
export function AdminSystem() {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('admin.system'))
  const services = useQuery({
    queryKey: [...KEY, 'services'],
    queryFn: ({ signal }) => get<Service[]>(`${A}/services`, signal),
    refetchInterval: 15_000,
  })
  const ai = useQuery({ queryKey: [...KEY, 'ai'], queryFn: ({ signal }) => get<AiHealth>(`${A}/ai`, signal), refetchInterval: 15_000 })
  return (
    <>
      <PageHead scene="servers" title={t('admin.system')} />
      <Panel title={t('admin.services')} flush>
        <Loaded query={services}>
          {(d) => (
            <Table<Service>
              caption={t('admin.services')}
              rows={d}
              id={(s) => s.service}
              columns={[
                { key: 's', head: t('admin.service'), main: true, cell: (s) => t(`service.${s.service}`) },
                {
                  key: 'l',
                  head: t('admin.responds'),
                  cell: (s) => <span className="ltr-data tabular-nums">{f.number(s.latencyMs)} ms</span>,
                },
                {
                  key: 'u',
                  head: t('billing.status'),
                  end: true,
                  cell: (s) => (
                    <Badge tone={s.status === 'UP' ? 'safe' : 'danger'}>{t(s.status === 'UP' ? 'admin.up' : 'admin.down')}</Badge>
                  ),
                },
              ]}
            />
          )}
        </Loaded>
      </Panel>
      <Panel title={t('admin.ai')} flush className="mt-5">
        <Loaded query={ai}>
          {(h) => (
            <>
              <div className="space-y-3 p-5">
                <Note tone={h.available ? 'safe' : 'warn'}>{t(h.available ? 'admin.aiOn' : 'admin.aiOff')}</Note>
                <p className="text-ink-2">
                  {t(h.ocr ? 'admin.ocrOn' : 'admin.ocrOff')} {t(h.transcription ? 'admin.voiceOn' : 'admin.voiceOff')}
                </p>
              </div>
              <Table<AiSaving>
                caption={t('admin.saving')}
                rows={h.savings}
                id={(s) => s.kind}
                columns={[
                  { key: 'k', head: t('admin.saving'), main: true, cell: (s) => t(`admin.saving.${s.kind}`) },
                  { key: 'n', head: t('admin.savingAnswers'), cell: (s) => f.number(s.answers) },
                  { key: 'a', head: t('admin.savingCalls'), cell: (s) => f.number(s.calls) },
                  { key: 't', head: t('admin.tokens'), end: true, cell: (s) => f.number(s.tokens) },
                ]}
              />
              {h.providers.length > 0 && (
                <Table
                  caption={t('admin.ai')}
                  rows={h.providers}
                  id={(p) => p.provider}
                  columns={[
                    {
                      key: 'p',
                      head: t('admin.provider'),
                      main: true,
                      cell: (p) => (
                        <span>
                          {p.provider}
                          <span className="ltr-data block text-[0.86rem] text-ink-2">{p.model}</span>
                        </span>
                      ),
                    },
                    {
                      key: 'c',
                      head: t('billing.status'),
                      cell: (p) => (
                        <Badge tone={!p.configured ? 'neutral' : p.circuit === 'CLOSED' ? 'safe' : 'danger'}>
                          {t(!p.configured ? 'admin.noKey' : `circuit.${p.circuit}`)}
                        </Badge>
                      ),
                    },
                    {
                      key: 'n',
                      head: t('admin.calls'),
                      cell: (p) => t('admin.callsValue', { calls: f.number(p.calls), failures: f.number(p.failures) }),
                    },
                    {
                      key: 'l',
                      head: t('admin.responds'),
                      cell: (p) => (p.averageLatencyMs ? <span className="ltr-data">{f.number(p.averageLatencyMs)} ms</span> : '—'),
                    },
                    { key: 't', head: t('admin.tokens'), end: true, cell: (p) => f.number((p.inputTokens ?? 0) + (p.outputTokens ?? 0)) },
                  ]}
                />
              )}
            </>
          )}
        </Loaded>
      </Panel>
    </>
  )
}
