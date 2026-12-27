import { useQuery } from '@tanstack/react-query'
import { BadgeCheck, KeyRound, MailOpen, MessageSquareWarning, Scale, Siren, type LucideIcon } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import { cx } from '@/design/cx'
import { Button, EmptyState, Loaded, PageHead } from '@/design/ui'
import { useAct } from '@/lib/act'
import { api, get, type Inbox, type Notice } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { useTitle } from '@/lib/title'

const ICON: Record<string, LucideIcon> = {
  'family-alert': MessageSquareWarning,
  'campaign-verified': BadgeCheck,
  'password-changed': KeyRound,
  'payments-at-risk': Siren,
  'dispute-accepted': Scale,
  'dispute-rejected': Scale,
}
export function NotificationsPage() {
  const { t } = useTranslation()
  useTitle(t('nav.notifications'))
  const q = useQuery({ queryKey: ['inbox'], queryFn: ({ signal }) => get<Inbox>('/api/v1/notifications', signal) })
  const all = useAct(() => api('POST', '/api/v1/notifications/read-all'), { refresh: [['inbox']] })
  return (
    <>
      <PageHead
        scene="mail"
        title={t('nav.notifications')}
        action={
          !!q.data?.unread && (
            <Button loading={all.isPending} onClick={() => all.mutate()}>
              {t('notice.readAll')}
            </Button>
          )
        }
      />
      <Loaded query={q}>
        {(d) =>
          d.items.length === 0 ? (
            <EmptyState title={t('notice.none')}>{t('notice.noneDetail')}</EmptyState>
          ) : (
            <ul className="divide-y divide-line rounded-lg border border-line bg-surface">
              {d.items.map((n) => (
                <One key={n.id} n={n} />
              ))}
            </ul>
          )
        }
      </Loaded>
    </>
  )
}
function One({ n }: { n: Notice }) {
  const { t } = useTranslation()
  const f = useFormat()
  const navigate = useNavigate()
  const read = useAct(() => api('POST', `/api/v1/notifications/${n.id}/read`), { refresh: [['inbox']] })
  const Icon = ICON[n.template] ?? MailOpen
  return (
    <li>
      <button
        type="button"
        onClick={() => {
          if (!n.read) read.mutate()
          if (n.link) navigate(n.link)
        }}
        className={cx(
          'flex w-full items-start gap-4 px-5 py-3.5 text-start transition-colors hover:bg-sunken/60',
          !n.read && 'bg-accent-soft/50',
        )}
      >
        <Icon className={cx('mt-0.5 size-5 shrink-0', n.read ? 'text-ink-2' : 'text-accent')} aria-hidden />
        <span className="flex-1">
          <span className={cx('block', !n.read && 'font-semibold')}>{t(`notice.${n.template}`, n.params)}</span>
          <span className="text-[0.88rem] text-ink-2">{f.ago(n.at)}</span>
        </span>
        {!n.read && (
          <span className="mt-2 size-2.5 shrink-0 rounded-full bg-accent">
            <span className="sr-only">{t('notice.unread')}</span>
          </span>
        )}
      </button>
    </li>
  )
}
