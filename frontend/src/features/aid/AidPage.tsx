import { useQuery } from '@tanstack/react-query'
import { ChevronRight } from 'lucide-react'
import type { CSSProperties } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
import { Scene } from '@/design/scenes'
import { SCENARIO_WORLD, TINTS } from '@/design/tints'
import { Badge, Button, ButtonLink, Loaded, Note, PageHead, Panel, TextLink } from '@/design/ui'
import { useAct } from '@/lib/act'
import { api, get, type AidPlan, type Incident, type IncidentSummary } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'

type Scenario = Incident['scenario']
const SCENARIOS = Object.keys(SCENARIO_WORLD) as Scenario[]

/** Someone here may be panicking: one question, seven large answers, then the first gesture. No account needed to read it. */
export function AidPage() {
  const { t } = useTranslation()
  useTitle(t('nav.aid'))
  const me = useMe()
  const [params] = useSearchParams()
  const from = params.get('from')
  return (
    <>
      <PageHead scene="aid" title={t('aid.title')}>
        {t('aid.lead')}
      </PageHead>
      <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
        {SCENARIOS.map((s) => (
          <li key={s} className="first:sm:max-xl:col-span-2 first:xl:col-span-3">
            <Link
              to={`/first-aid/${s}${from ? `?from=${from}` : ''}`}
              className="page-head group flex h-full min-h-28 items-center gap-4 rounded-lg border border-line ps-5 transition-colors hover:border-accent"
              style={{ '--tint': `var(--h-${TINTS[SCENARIO_WORLD[s]!]})` } as CSSProperties}
            >
              <span className="flex-1 py-4 text-[1.05rem] font-semibold leading-snug">
                {t(`scenario.${s}`)}
                <ChevronRight className="ms-1 inline size-5 text-accent rtl:-scale-x-100" aria-hidden />
              </span>
              <Scene name={SCENARIO_WORLD[s]!} className="h-28 shrink-0 self-end transition-transform group-hover:-translate-y-0.5" />
            </Link>
          </li>
        ))}
      </ul>
      {me && <Past />}
    </>
  )
}
function Past() {
  const { t } = useTranslation()
  const f = useFormat()
  const { data } = useQuery({ queryKey: ['incidents'], queryFn: ({ signal }) => get<IncidentSummary[]>('/api/v1/incidents', signal) })
  if (!data?.length) return null
  return (
    <Panel title={t('aid.past')} flush className="mt-6">
      <ul className="divide-y divide-line">
        {data.map((i) => (
          <li key={i.id}>
            <Link
              to={`/incidents/${i.id}`}
              className="flex flex-wrap items-center justify-between gap-3 px-5 py-3.5 transition-colors hover:bg-sunken/60"
            >
              <span>
                <span className="font-semibold">{t(`scenario.${i.scenario}`)}</span>
                <span className="block text-[0.9rem] text-ink-2">
                  {f.date(i.createdAt)} · {t('aid.progress', { done: i.stepsDone, total: i.stepsTotal })}
                </span>
              </span>
              <Badge tone={i.status === 'RESOLVED' ? 'safe' : 'warn'}>{t(`incident.${i.status}`)}</Badge>
            </Link>
          </li>
        ))}
      </ul>
    </Panel>
  )
}

export function AidPlanPage() {
  const { scenario = '' } = useParams()
  const { t, i18n } = useTranslation()
  const me = useMe()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const q = useQuery({
    queryKey: ['public', 'aid', scenario, i18n.language],
    queryFn: ({ signal }) => get<AidPlan>(`/api/v1/public/first-aid/${scenario}`, signal),
  })
  const start = useAct(() => api<Incident>('POST', '/api/v1/incidents', { body: { scenario, submissionId: params.get('from') } }), {
    refresh: [['incidents']],
    onSuccess: (i) => navigate(`/incidents/${i.id}`),
  })
  const known = SCENARIOS.some((s) => s === scenario)
  useTitle(known ? t(`scenario.${scenario}`) : t('nav.aid'))
  return (
    <>
      <TextLink to="/first-aid">{t('aid.other')}</TextLink>
      <Loaded query={q}>
        {(p) => (
          <>
            <div className="mt-4">
              <PageHead scene={SCENARIO_WORLD[p.scenario]} title={t(`scenario.${p.scenario}`)}>
                {t('aid.order')}
              </PageHead>
            </div>
            <ol className="divide-y divide-line rounded-lg border border-line bg-surface">
              {p.steps.map((s, i) => (
                <li key={s.code} className="flex gap-4 px-5 py-4">
                  <span
                    className={`grid size-9 shrink-0 place-items-center rounded-sm font-display font-bold ${s.urgent ? 'bg-danger text-surface' : 'bg-muted-soft'}`}
                  >
                    {i + 1}
                  </span>
                  <div className="pt-1">
                    <h2 className="text-[1.02rem]">
                      {s.title}{' '}
                      {s.urgent && (
                        <Badge tone="danger" className="ms-1">
                          {t('aid.now')}
                        </Badge>
                      )}
                    </h2>
                    <p className="mt-1 text-ink-2">{s.detail}</p>
                  </div>
                </li>
              ))}
            </ol>
            <Note className="mt-5">{t('aid.noGuarantee')}</Note>
            <div className="mt-6 flex flex-wrap items-center gap-4">
              {me ? (
                <Button variant="primary" size="lg" loading={start.isPending} onClick={() => start.mutate()}>
                  {t('aid.start')}
                </Button>
              ) : (
                <ButtonLink variant="primary" size="lg" to={`/login?next=${encodeURIComponent(`/first-aid/${scenario}`)}`}>
                  {t('aid.signIn')}
                </ButtonLink>
              )}
              <span className="min-w-0 flex-1 basis-60 text-[0.9rem] text-ink-2">{t('aid.startDetail')}</span>
            </div>
          </>
        )}
      </Loaded>
    </>
  )
}
