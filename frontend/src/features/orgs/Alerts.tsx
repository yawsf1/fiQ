import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import {
  Badge,
  Button,
  DemoTag,
  EmptyState,
  Loaded,
  Menu,
  MenuItem,
  Note,
  PageHead,
  Pagination,
  Panel,
  Segmented,
  Table,
} from '@/design/ui'
import { useAct } from '@/lib/act'
import { api, get, query, type Org, type Page, type PaymentAlert } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { useTitle } from '@/lib/title'
import { VerdictBadge, WithOrg } from './OrgPages'

const OUTCOMES = ['CONTACTED', 'RECALLED', 'DISMISSED'] as const

export function OrgAlerts() {
  return <WithOrg>{(o) => <Alerts o={o} />}</WithOrg>
}
/** Payments that looked normal when they left, to accounts that turned out to be dangerous. */
function Alerts({ o }: { o: Org }) {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('org.alerts'))
  const [show, setShow] = useState<'open' | 'all'>('open')
  const [page, setPage] = useState(0)
  const q = useQuery({
    queryKey: ['org', o.id, 'alerts', show, page],
    queryFn: ({ signal }) => get<Page<PaymentAlert>>(`/api/v1/orgs/${o.id}/alerts${query({ open: show === 'open', page })}`, signal),
    placeholderData: keepPreviousData,
    refetchInterval: 5000,
  })
  const handle = useAct(
    (v: { id: string; outcome: (typeof OUTCOMES)[number] }) =>
      api('POST', `/api/v1/orgs/${o.id}/alerts/${v.id}/outcome`, { body: { outcome: v.outcome } }),
    { done: 'common.saved', refresh: [['org', o.id, 'alerts']] },
  )
  const analyst = ['OWNER', 'ADMIN', 'ANALYST'].includes(o.role)
  return (
    <>
      <PageHead
        scene="alerts"
        title={t('org.alerts')}
        action={
          <Segmented
            label={t('org.alerts')}
            value={show}
            onChange={(v) => {
              setShow(v)
              setPage(0)
            }}
            options={[
              { value: 'open', label: t('alerts.open') },
              { value: 'all', label: t('common.all') },
            ]}
          />
        }
      >
        {t('alerts.lead')}
      </PageHead>
      <Loaded query={q}>
        {(d) =>
          d.items.length === 0 ? (
            <EmptyState title={t('alerts.none')}>{t('alerts.noneDetail')}</EmptyState>
          ) : (
            <Panel title={t('alerts.title')} detail={t('alerts.detail')} flush>
              <Table<PaymentAlert>
                caption={t('org.alerts')}
                rows={d.items}
                id={(a) => a.id}
                columns={[
                  {
                    key: 's',
                    head: t('alerts.account'),
                    main: true,
                    cell: (a) => (
                      <span className="inline-flex flex-wrap items-center gap-2">
                        <bdi className="ltr-data font-medium">{a.subject}</bdi>
                        {a.demo && <DemoTag />}
                      </span>
                    ),
                  },
                  { key: 'v', head: t('org.verdict'), cell: (a) => <VerdictBadge verdict={a.verdict} /> },
                  { key: 'n', head: t('alerts.payments'), cell: (a) => <span className="tabular-nums">{f.number(a.payments)}</span> },
                  { key: 'a', head: t('billing.amount'), cell: (a) => <span className="tabular-nums">{f.mad(a.amountMad)}</span> },
                  { key: 'l', head: t('alerts.last'), cell: (a) => f.ago(a.lastPaidAt) },
                  {
                    key: 'o',
                    head: t('billing.status'),
                    end: true,
                    cell: (a) =>
                      a.outcome ? (
                        <span className="inline-block">
                          <Badge tone={a.outcome === 'RECALLED' ? 'safe' : 'neutral'}>{t(`alerts.${a.outcome}`)}</Badge>
                          <span className="mt-0.5 block text-[0.82rem] text-ink-2">
                            <bdi>{a.handledBy}</bdi>
                          </span>
                        </span>
                      ) : analyst ? (
                        <Menu trigger={<Button size="sm">{t('alerts.handle')}</Button>}>
                          {OUTCOMES.map((x) => (
                            <MenuItem key={x} onSelect={() => handle.mutate({ id: a.id, outcome: x })}>
                              {t(`alerts.${x}`)}
                            </MenuItem>
                          ))}
                        </Menu>
                      ) : (
                        <Badge tone="danger">{t('alerts.open')}</Badge>
                      ),
                  },
                ]}
              />
              <Pagination page={d.page} size={d.size} total={d.total} onChange={setPage} />
            </Panel>
          )
        }
      </Loaded>
      <Note className="mt-5">{t('alerts.note')}</Note>
    </>
  )
}
