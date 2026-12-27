import { useTranslation } from 'react-i18next'
import { ButtonLink, EmptyState } from '@/design/ui'
import { useTitle } from '@/lib/title'

export function NotFound() {
  const { t } = useTranslation()
  useTitle(t('notFound.title'))
  return (
    <EmptyState
      as="h1"
      scene="empty"
      title={t('notFound.title')}
      action={
        <ButtonLink variant="primary" to="/">
          {t('notFound.home')}
        </ButtonLink>
      }
    >
      {t('notFound.detail')}
    </EmptyState>
  )
}
export function Forbidden() {
  const { t } = useTranslation()
  useTitle(t('forbidden.title'))
  return (
    <EmptyState
      as="h1"
      scene="lock"
      title={t('forbidden.title')}
      action={
        <ButtonLink variant="primary" to="/check">
          {t('nav.check')}
        </ButtonLink>
      }
    >
      {t('forbidden.detail')}
    </EmptyState>
  )
}
