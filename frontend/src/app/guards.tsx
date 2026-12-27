import type { ReactNode } from 'react'
import { Navigate, Outlet, useLocation, useParams, useSearchParams } from 'react-router'
import { ErrorState, PageLoading } from '@/design/ui'
import { homeOf, mayOpen, safePath, type OrgSection } from '@/lib/access'
import { useBootstrap, useMe } from '@/lib/session'
import { Forbidden } from './NotFound'

/**
 * Every rule about who may open a page. Routes in App.tsx sit under exactly one of these; pages themselves do not check.
 * This is for the person's convenience: the gateway and the services refuse the same things on their own.
 */
const Waiting = () => (
  <div className="p-6 sm:p-10">
    <PageLoading />
  </div>
)

/** Signing in, registering and asking for a new password make no sense with a session: go where they were heading, or to the app. */
export function GuestOnly() {
  const { data, isPending } = useBootstrap()
  const location = useLocation()
  const [params] = useSearchParams()
  if (isPending) return <Waiting />
  if (data?.me)
    return (
      <Navigate
        to={safePath((location.state as { from?: string } | null)?.from) ?? safePath(params.get('next')) ?? homeOf(data.me)}
        replace
      />
    )
  return <Outlet />
}

/** Pages opened from an email. Without the token there is nothing to do there. */
export function WithToken({ otherwise }: { otherwise: string }) {
  const [params] = useSearchParams()
  return params.get('token') ? <Outlet /> : <Navigate to={otherwise} replace />
}

export function RequireUser({ role }: { role?: string }) {
  const { data, isPending, error, refetch } = useBootstrap()
  const location = useLocation()
  if (isPending) return <Waiting />
  // An outage is not a sign-out: say so instead of asking for a password that cannot work.
  if (!data) return <Problem error={error} retry={() => void refetch()} />
  if (!data.me) return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />
  if (role && !data.me.user.roles.includes(role)) return <Navigate to="/forbidden" replace />
  return <Outlet />
}
const Problem = ({ error, retry }: { error: unknown; retry: () => void }): ReactNode => (
  <main className="p-6 sm:p-10">
    <ErrorState error={error} retry={retry} />
  </main>
)

/** Membership and role. An organisation the person does not belong to looks exactly like one that does not exist. */
export function RequireOrg({ section }: { section: OrgSection }) {
  const { orgId } = useParams()
  const me = useMe()
  const { refetch } = useBootstrap()
  if (!me?.account) return <ErrorState error={undefined} retry={() => void refetch()} />
  const orgs = me.account.organizations
  const org = orgs.find((o) => o.id === orgId)
  return org && mayOpen(section, org, orgs) ? <Outlet /> : <Forbidden />
}
