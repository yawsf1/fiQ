import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router'
import { ButtonLink, EmptyState, Loaded, PageHead, Pagination, Segmented } from '@/design/ui'
import { get, query, type Page, type SubmissionSummary } from '@/lib/api'
import { useTitle } from '@/lib/title'
import { SubmissionRow } from './Recent'

const FILTERS = ['ALL', 'HIGH', 'CONFIRMED_CAMPAIGN', 'ELEVATED', 'LOW', 'UNKNOWN'] as const
type Filter = (typeof FILTERS)[number]

export function HistoryPage() {
  const { t } = useTranslation()
  useTitle(t('nav.history'))
  const [params, setParams] = useSearchParams()
  const page = Number(params.get('page') ?? 0)
  const risk = (params.get('risk') ?? 'ALL') as Filter
  const list = useQuery({
    queryKey: ['submissions', page, risk],
    queryFn: ({ signal }) =>
      get<Page<SubmissionSummary>>(`/api/v1/submissions${query({ page, size: 15, risk: risk === 'ALL' ? null : risk })}`, signal),
    placeholderData: keepPreviousData,
  })
  const go = (p: number, r: Filter) => setParams({ ...(p && { page: String(p) }), ...(r !== 'ALL' && { risk: r }) })
  return (
    <>
      <PageHead scene="history" title={t('history.title')}>
        {t('history.lead')}
      </PageHead>
      <Segmented
        value={risk}
        onChange={(r) => go(0, r)}
        label={t('history.filter')}
        options={FILTERS.map((r) => ({ value: r, label: r === 'ALL' ? t('common.all') : t(`risk.${r}.badge`) }))}
      />
      <div className="mt-4">
        <Loaded query={list}>
          {(d) =>
            d.items.length === 0 ? (
              <EmptyState
                title={t(risk === 'ALL' ? 'history.empty' : 'history.emptyFilter')}
                action={
                  risk === 'ALL' && (
                    <ButtonLink variant="primary" to="/check">
                      {t('nav.check')}
                    </ButtonLink>
                  )
                }
              />
            ) : (
              <section className="rounded-lg border border-line bg-surface">
                <ul className="divide-y divide-line">
                  {d.items.map((i) => (
                    <SubmissionRow key={i.id} item={i} />
                  ))}
                </ul>
                <Pagination page={d.page} size={d.size} total={d.total} onChange={(p) => go(p, risk)} />
              </section>
            )
          }
        </Loaded>
      </div>
    </>
  )
}
