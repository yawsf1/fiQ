import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { useDeferredValue, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router'
import { BarChart } from '@/design/BarChart'
import {
  Badge,
  Button,
  Card,
  DemoTag,
  EmptyState,
  Input,
  Loaded,
  Note,
  PageHead,
  Pagination,
  Panel,
  Segmented,
  Select,
  Stat,
  Switch,
} from '@/design/ui'
import { get, query, type CampaignSummary, type Page, type Radar } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { useTitle } from '@/lib/title'
import { CATEGORIES } from '../check/kinds'
import { RegionMap } from './RegionMap'

export function RadarPage() {
  const { t } = useTranslation()
  const f = useFormat()
  useTitle(t('nav.radar'))
  const [params, setParams] = useSearchParams()
  const days = params.get('days') ?? '30'
  const category = params.get('category') ?? 'ALL'
  const community = params.get('source') === 'COMMUNITY'
  const set = (k: string, v: string | null) =>
    setParams(
      (p) => {
        if (v) p.set(k, v)
        else p.delete(k)
        return p
      },
      { replace: true },
    )
  const radar = useQuery({
    queryKey: ['public', 'radar', days, category, community],
    queryFn: ({ signal }) =>
      get<Radar>(
        `/api/v1/public/radar${query({ days, category: category === 'ALL' ? null : category, source: community ? 'COMMUNITY' : 'ALL' })}`,
        signal,
      ),
    placeholderData: keepPreviousData,
    refetchInterval: 5000,
  })
  return (
    <>
      <PageHead scene="radar" title={t('radar.title')}>
        {t('radar.lead')}
      </PageHead>
      <div className="flex flex-wrap items-center gap-x-5 gap-y-3 rounded-lg border border-line bg-surface px-5 py-3.5">
        <Segmented
          label={t('radar.period')}
          value={days}
          onChange={(v) => set('days', v)}
          options={[
            ...['7', '30', '90'].map((d) => ({ value: d, label: t('radar.days', { count: Number(d) }) })),
            { value: '365', label: t('radar.years', { count: 1 }) },
            { value: '1095', label: t('radar.years', { count: 3 }) },
          ]}
        />
        <Select
          label={t('radar.category')}
          value={category}
          onChange={(v) => set('category', v === 'ALL' ? null : v)}
          className="w-auto min-w-52"
          options={[
            { value: 'ALL', label: t('radar.allCategories') },
            ...CATEGORIES.map((c) => ({ value: c as string, label: t(`category.${c}`) })),
          ]}
        />
        <Switch checked={community} onChange={(v) => set('source', v ? 'COMMUNITY' : null)} label={t('radar.communityOnly')} />
      </div>
      <div className="mt-5">
        <Loaded query={radar}>
          {(r) => (
            <>
              {r.demoReports > 0 && !community && (
                <Note tone="warn" className="mb-5">
                  {t('radar.demoNote', { demo: f.number(r.demoReports), real: f.number(r.communityReports) })}
                </Note>
              )}
              {r.reports === 0 ? (
                <EmptyState
                  title={t('radar.empty')}
                  action={community && <Button onClick={() => set('source', null)}>{t('radar.showDemo')}</Button>}
                >
                  {t('radar.emptyDetail')}
                </EmptyState>
              ) : (
                <>
                  <div className="grid gap-5 sm:grid-cols-2 xl:grid-cols-4">
                    <Stat
                      label={t('radar.total')}
                      value={<Live value={r.reports} scope={radar.isPlaceholderData ? '' : `${days}${category}${community}`} />}
                      detail={t('radar.totalDetail')}
                    />
                    <Stat label={t('radar.community')} value={f.number(r.communityReports)} detail={t('radar.communityDetail')} />
                    <Stat label={t('radar.activeCampaigns')} value={f.number(r.activeCampaigns)} detail={t('radar.activeDetail')} />
                    <Stat
                      label={t('radar.topKind')}
                      value={<span className="text-[1.15rem]">{t(`category.${r.categories[0]!.category}`)}</span>}
                      detail={t('radar.reports', { count: r.categories[0]!.reports, n: f.number(r.categories[0]!.reports) })}
                    />
                  </div>
                  <Panel title={t('radar.where')} className="mt-5">
                    <RegionMap regions={r.regions} />
                    <p className="mt-3 text-[0.88rem] text-ink-2">{t('radar.anonymity')}</p>
                  </Panel>
                  <div className="mt-5 grid gap-5 xl:grid-cols-[1.5fr_1fr]">
                    <Card>
                      <BarChart
                        label={t('radar.when')}
                        bucket={r.bucket}
                        data={r.timeline.map((d) => ({ day: d.day, value: d.reports }))}
                        unit={(n) => t('radar.reports', { count: n, n: f.number(n) })}
                      />
                    </Card>
                    <Panel title={t('radar.what')}>
                      <ul className="space-y-2.5">
                        {r.categories
                          .filter((c) => c.reports > 0)
                          .slice(0, 7)
                          .map((c) => (
                            <li key={c.category}>
                              <button
                                type="button"
                                onClick={() => set('category', category === c.category ? null : c.category)}
                                className="group w-full text-start"
                              >
                                <span className="flex justify-between gap-4 text-[0.94rem]">
                                  <span className="link link-quiet link-group text-ink">{t(`category.${c.category}`)}</span>
                                  <span className="tabular-nums">{f.number(c.reports)}</span>
                                </span>
                                <span
                                  className="mt-1 block h-2 rounded-e-sm bg-chart"
                                  style={{ width: `${Math.max(2, (c.reports / Math.max(...r.categories.map((x) => x.reports))) * 100)}%` }}
                                />
                              </button>
                            </li>
                          ))}
                      </ul>
                    </Panel>
                  </div>
                </>
              )}
            </>
          )}
        </Loaded>
      </div>
      <Campaigns />
    </>
  )
}

function Campaigns() {
  const { t } = useTranslation()
  const [text, setText] = useState('')
  const [page, setPage] = useState(0)
  const q = useDeferredValue(text.trim())
  const list = useQuery({
    queryKey: ['public', 'campaigns', q, page],
    queryFn: ({ signal }) => get<Page<CampaignSummary>>(`/api/v1/public/campaigns${query({ q, page, size: 8 })}`, signal),
    placeholderData: keepPreviousData,
  })
  return (
    <Panel
      id="campaigns"
      title={t('radar.campaigns')}
      flush
      className="mt-5"
      action={
        <div className="relative w-full sm:w-72">
          <Search className="pointer-events-none absolute inset-y-0 start-3 my-auto size-4.5 text-ink-2" aria-hidden />
          <Input
            type="search"
            aria-label={t('radar.search')}
            placeholder={t('radar.search')}
            maxLength={80}
            className="ps-10"
            value={text}
            onChange={(e) => {
              setText(e.target.value)
              setPage(0)
            }}
          />
        </div>
      }
    >
      <Loaded query={list}>
        {(d) =>
          d.items.length === 0 ? (
            <EmptyState bare title={t('radar.noCampaign')} />
          ) : (
            <>
              <ul className="divide-y divide-line">
                {d.items.map((c) => (
                  <CampaignRow key={c.id} c={c} to={`/radar/${c.id}`} />
                ))}
              </ul>
              <Pagination page={d.page} size={d.size} total={d.total} onChange={setPage} />
            </>
          )
        }
      </Loaded>
    </Panel>
  )
}
/** A report that arrives while someone is looking shows up as a mark next to the figure. */
function Live({ value, scope }: { value: number; scope: string }) {
  const { t } = useTranslation()
  const f = useFormat()
  const [from, setFrom] = useState({ scope, value })
  if (from.scope !== scope) setFrom({ scope, value })
  const more = from.scope === scope ? value - from.value : 0
  return (
    <span className="flex flex-wrap items-center gap-2.5">
      {f.number(value)}
      {more > 0 && (
        <Badge tone="accent" className="rise" key={more}>
          {t('live.more', { n: f.number(more) })}
        </Badge>
      )}
    </span>
  )
}

export function CampaignStatus({ status }: { status: CampaignSummary['status'] }) {
  const { t } = useTranslation()
  return (
    <Badge tone={status === 'VERIFIED' ? 'danger' : status === 'CANDIDATE' ? 'warn' : 'neutral'}>{t(`campaignStatus.${status}`)}</Badge>
  )
}
export function CampaignRow({ c, to }: { c: CampaignSummary; to: string }) {
  const { t } = useTranslation()
  const f = useFormat()
  return (
    <li>
      <Link to={to} className="flex flex-wrap items-center gap-x-5 gap-y-1.5 px-5 py-3.5 transition-colors hover:bg-sunken/60">
        <span className="min-w-0 flex-1 basis-64">
          <span className="flex flex-wrap items-center gap-2">
            <bdi className="font-semibold">{c.name}</bdi>
            {c.demo && <DemoTag />}
          </span>
          <span className="block text-[0.9rem] text-ink-2">
            {t(`category.${c.category}`)} · {t('campaign.seen', { when: f.ago(c.lastSeen) })}
          </span>
        </span>
        <span className="text-[0.92rem] tabular-nums">{t('radar.reports', { count: c.reports, n: f.number(c.reports) })}</span>
        <CampaignStatus status={c.status} />
      </Link>
    </li>
  )
}
