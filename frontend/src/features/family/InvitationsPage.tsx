import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import { Button, ButtonLink, Card, EmptyState, Loaded, PageHead } from '@/design/ui'
import { useAct } from '@/lib/act'
import { api, get, type Invitation } from '@/lib/api'
import { useFormat } from '@/lib/format'
import { SESSION } from '@/lib/session'
import { useTitle } from '@/lib/title'

export function InvitationsPage() {
  const { t } = useTranslation()
  useTitle(t('invite.title'))
  const q = useQuery({ queryKey: ['invitations'], queryFn: ({ signal }) => get<Invitation[]>('/api/v1/invitations', signal) })
  return (
    <>
      <PageHead scene="mail" title={t('invite.title')} />
      <Loaded query={q}>
        {(d) =>
          d.length === 0 ? (
            <EmptyState title={t('invite.none')} action={<ButtonLink to="/check">{t('nav.check')}</ButtonLink>}>
              {t('invite.noneDetail')}
            </EmptyState>
          ) : (
            <ul className="space-y-4">
              {d.map((i) => (
                <One key={i.id} i={i} />
              ))}
            </ul>
          )
        }
      </Loaded>
    </>
  )
}
function One({ i }: { i: Invitation }) {
  const { t } = useTranslation()
  const f = useFormat()
  const navigate = useNavigate()
  const family = i.kind === 'FAMILY'
  const answer = useAct((a: 'accept' | 'decline') => api('POST', `/api/v1/invitations/${i.id}/${a}`), {
    refresh: [['invitations'], SESSION, ['family']],
    onSuccess: (_, a) => a === 'accept' && family && navigate('/family'),
  })
  return (
    <li>
      <Card>
        <h2 className="text-[1.08rem]">{t(family ? 'invite.family' : 'invite.org', { name: i.invitedBy, target: i.targetName })}</h2>
        <p className="mt-2 text-ink-2">{family ? t('invite.familyDetail') : t('invite.orgDetail', { role: t(`role.${i.role}`) })}</p>
        <p className="mt-1 text-[0.9rem] text-ink-2">{t('invite.pending', { date: f.date(i.expiresAt) })}</p>
        <div className="mt-5 flex gap-3">
          <Button variant="primary" loading={answer.isPending} onClick={() => answer.mutate('accept')}>
            {t('invite.accept')}
          </Button>
          <Button disabled={answer.isPending} onClick={() => answer.mutate('decline')}>
            {t('invite.decline')}
          </Button>
        </div>
      </Card>
    </li>
  )
}
