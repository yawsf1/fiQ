import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { useParams } from 'react-router'
import { BarChart } from '@/design/BarChart'
import { Badge, ButtonLink, Card, DemoTag, Loaded, Note, Panel, TextLink } from '@/design/ui'
import { get, type CampaignDetail } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'
import { Indicator } from '../check/ResultPage'
import { CampaignStatus } from './RadarPage'

export function CampaignPage() {
  const { id } = useParams()
  const { t } = useTranslation()
  const q = useQuery({
    queryKey: ['public', 'campaign', id],
    queryFn: ({ signal }) => get<CampaignDetail>(`/api/v1/public/campaigns/${id}`, signal),
  })
  useTitle(q.data?.campaign.name)
  return (
    <>
      <TextLink to="/radar">{t('campaign.back')}</TextLink>
      <Loaded query={q}>{(d) => <Detail d={d} />}</Loaded>
    </>
  )
}

export function CampaignFacts({ d }: { d: CampaignDetail }) {
  const { t } = useTranslation()
  const f = useFormat()
  const c = d.campaign
  return (
    <p className="mt-4 text-ink-2">
      {t('campaign.facts', {
        reports: f.number(c.reports),
        people: f.number(c.reporters),
        from: f.date(c.firstSeen),
        to: f.date(c.lastSeen),
      })}{' '}
      {t(`activity.${c.activity}`)}
    </p>
  )
}

/** The same scam in each language people received it in: a stranger to one wording recognises another. */
function Tellings({ d }: { d: CampaignDetail }) {
  const { t } = useTranslation()
  const f = useFormat()
  if (!d.sample) return null
  const many = d.tellings.length > 1
  return (
    <Panel
      title={many ? t('campaign.tellings', { count: d.tellings.length, n: f.number(d.tellings.length) }) : t('campaign.sample')}
      detail={t('campaign.redacted')}
      className="mt-5"
    >
      {many ? (
        <ul className="grid gap-x-8 gap-y-5 md:grid-cols-2">
          {d.tellings.map((x) => (
            <li key={x.language} className="min-w-0 border-s-4 border-accent ps-4">
              <p className="text-[0.88rem] text-ink-2">
                {t(`language.${x.language}`)} · {t('radar.reports', { count: x.reports, n: f.number(x.reports) })}
              </p>
              <blockquote dir="auto" className="mt-1 [overflow-wrap:anywhere]">
                {x.text}
              </blockquote>
            </li>
          ))}
        </ul>
      ) : (
        <blockquote dir="auto" className="text-[1.04rem] [overflow-wrap:anywhere]">
          {d.sample}
        </blockquote>
      )}
    </Panel>
  )
}

function Detail({ d }: { d: CampaignDetail }) {
  const { t } = useTranslation()
  const f = useFormat()
  const me = useMe()
  const c = d.campaign
  return (
    <article className="mt-4">
      <div className="flex flex-wrap items-center gap-2">
        <CampaignStatus status={c.status} />
        <Badge>{t(`category.${c.category}`)}</Badge>
        {c.demo && <DemoTag />}
      </div>
      <h1 tabIndex={-1} className="mt-3">
        <bdi>{c.name}</bdi>
      </h1>
      {d.description && (
        <p className="mt-2 max-w-3xl text-[1.05rem]" dir="auto">
          {d.description}
        </p>
      )}
      <CampaignFacts d={d} />
      <Note className="mt-4" tone={c.status === 'VERIFIED' ? 'info' : 'warn'}>
        {t(c.status === 'VERIFIED' ? 'campaign.verified' : 'campaign.candidate')}
      </Note>
      <Tellings d={d} />
      <div className="mt-5 actions">
        <ButtonLink variant="primary" to={me ? '/check' : '/#check'}>
          {t('campaign.compare')}
        </ButtonLink>
        <ButtonLink to="/first-aid">{t('campaign.aid')}</ButtonLink>
      </div>
      <div className="mt-5 grid items-start gap-5 xl:grid-cols-2">
        <Card>
          <BarChart
            label={t('radar.when')}
            data={d.timeline.map((x) => ({ day: x.day, value: x.reports }))}
            unit={(n) => t('radar.reports', { count: n, n: f.number(n) })}
          />
        </Card>
        {d.regions.some((r) => !r.suppressed) && (
          <Panel title={t('radar.where')} flush>
            <ul className="divide-y divide-line">
              {d.regions
                .filter((r) => !r.suppressed)
                .map((r) => (
                  <li key={r.region} className="flex justify-between px-5 py-2.5">
                    <span>{t(`region.${r.region}`)}</span>
                    <span className="tabular-nums">{f.number(r.reports)}</span>
                  </li>
                ))}
            </ul>
          </Panel>
        )}
        {d.indicators.length > 0 && (
          <Panel title={t('campaign.indicators')} flush>
            {me ? (
              <ul className="divide-y divide-line">
                {d.indicators.map((i) => (
                  <Indicator key={i.id} i={i} />
                ))}
              </ul>
            ) : (
              <>
                <ul className="divide-y divide-line">
                  {d.indicators.map((i) => (
                    <li key={i.id} className="flex flex-wrap justify-between gap-3 px-5 py-2.5">
                      <span className="ltr-data font-medium [overflow-wrap:anywhere]">{i.display}</span>
                      <span className="text-[0.9rem] text-ink-2">{t('indicator.known', { count: i.independentReporters })}</span>
                    </li>
                  ))}
                </ul>
                <p className="border-t border-line px-5 py-3 text-[0.92rem] text-ink-2">
                  <TextLink to="/login">{t('campaign.signIn')}</TextLink>
                </p>
              </>
            )}
          </Panel>
        )}
        {d.history.length > 0 && (
          <Panel title={t('campaign.history')}>
            <ol className="space-y-2">
              {d.history.map((h, i) => (
                <li key={i} className="flex flex-wrap gap-x-3 text-[0.95rem]">
                  <span className="text-ink-2">{f.date(h.at)}</span>
                  <span>{t(`moderation.${h.action}`, { defaultValue: h.action })}</span>
                </li>
              ))}
            </ol>
          </Panel>
        )}
      </div>
    </article>
  )
}
