import { useQuery } from '@tanstack/react-query'
import { ChevronRight, Image, Landmark, Link2, MessageSquareText, Mic, Phone } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Panel, TextLink } from '@/design/ui'
import { get, type Page, type SubmissionSummary } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { RiskBadge } from './Verdict'

const ICONS = { TEXT: MessageSquareText, URL: Link2, PHONE: Phone, RIB: Landmark, IMAGE: Image, VOICE: Mic }

export function SubmissionRow({ item }: { item: SubmissionSummary }) {
  const { t } = useTranslation()
  const f = useFormat()
  const Icon = ICONS[item.kind]
  const verdict = item.risk ? (
    <RiskBadge risk={item.risk} />
  ) : (
    <span className="text-[0.88rem] text-ink-2">{t(`status.${item.status}`)}</span>
  )
  return (
    <li>
      <Link to={`/results/${item.id}`} className="flex items-center gap-3.5 px-4 sm:px-5 py-3.5 transition-colors hover:bg-sunken/60">
        <Icon className="size-5 shrink-0 text-ink-2" aria-label={t(`kind.${item.kind}`)} />
        <span className="min-w-0 flex-1">
          <bdi className="block truncate font-medium" dir="auto">
            {item.preview || t(`kind.${item.kind}`)}
          </bdi>
          <span className="mt-1 flex flex-wrap items-center gap-x-2.5 gap-y-1 text-[0.86rem] text-ink-2">
            <span className="sm:hidden">{verdict}</span>
            {f.ago(item.createdAt)}
            {item.duplicate && ` · ${t('history.duplicate')}`}
          </span>
        </span>
        <span className="max-sm:hidden">{verdict}</span>
        <ChevronRight className="size-4 text-ink-2 shrink-0 rtl:-scale-x-100" aria-hidden />
      </Link>
    </li>
  )
}

export function Recent() {
  const { t } = useTranslation()
  const { data } = useQuery({
    queryKey: ['submissions', 'recent'],
    queryFn: ({ signal }) => get<Page<SubmissionSummary>>('/api/v1/submissions?size=5', signal),
  })
  if (!data?.items.length) return null
  return (
    <Panel title={t('check.recent')} action={<TextLink to="/history">{t('check.all')}</TextLink>} flush className="mt-6">
      <ul className="divide-y divide-line">
        {data.items.map((i) => (
          <SubmissionRow key={i.id} item={i} />
        ))}
      </ul>
    </Panel>
  )
}
