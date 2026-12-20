import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import { ButtonLink, EmptyState, PageLoading } from '@/design/ui'
import { takeShared } from '@/lib/device'
import { useBootstrap } from '@/lib/session'
import { useTitle } from '@/lib/title'

/** Where "Share, then fiQ" lands. Passes the content straight to the check, so sharing is the only gesture needed. */
export function SharePage() {
  const { t } = useTranslation()
  useTitle(t('shared.title'))
  const session = useBootstrap()
  const me = session.data?.me
  const navigate = useNavigate()
  const [empty, setEmpty] = useState(false)
  const target = me ? '/check' : '/'
  useEffect(() => {
    if (session.isPending) return
    let gone = false
    void takeShared()
      .catch(() => undefined)
      .then((shared) => {
        if (shared) void navigate(target, { replace: true, state: { shared } })
        else if (!gone) setEmpty(true)
      })
    return () => {
      gone = true
    }
  }, [navigate, target, session.isPending])
  if (!empty) return <PageLoading />
  return (
    <EmptyState
      as="h1"
      mood="calm"
      title={t('shared.empty')}
      action={
        <ButtonLink variant="primary" to={me ? '/check' : '/#check'}>
          {t('nav.check')}
        </ButtonLink>
      }
    >
      {t('shared.emptyDetail')}
    </EmptyState>
  )
}
