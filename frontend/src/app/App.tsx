import { MutationCache, QueryCache, QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { Tooltip } from 'radix-ui'
import { Component, lazy, type ComponentType, type ReactNode } from 'react'
import { createBrowserRouter, RouterProvider, type RouteObject } from 'react-router'
import { toast, Toaster } from '@/design/toast'
import { ErrorState } from '@/design/ui'
import { ApiError } from '@/lib/api'
import type { OrgSection } from '@/lib/access'
import { useSignedOutListener } from '@/lib/session'
import { GuestOnly, RequireOrg, RequireUser, WithToken } from './guards'
import { Forbidden, NotFound } from './NotFound'
import { AdaptiveLayout, AppLayout, PublicLayout } from './shell'

/** Queries render their own error state; background refresh failures and actions speak through the toaster. */
export const createClient = () =>
  new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 10_000,
        refetchOnWindowFocus: true,
        retry: (n, e) => n < 2 && e instanceof ApiError && (e.status === 0 || e.status >= 502),
      },
      mutations: { retry: false },
    },
    queryCache: new QueryCache({
      onError: (e, q) => {
        if (q.state.data !== undefined && q.queryKey[0] !== 'inbox') toast.error(e)
      },
    }),
    mutationCache: new MutationCache({
      onError: (e, _v, _c, m) => {
        if (!m.meta?.inline) toast.error(e)
      },
    }),
  })

const page = <M extends Record<string, unknown>>(load: () => Promise<M>, name: keyof M) => {
  const C = lazy(async () => ({ default: (await load())[name] as ComponentType }))
  return <C />
}
const landing = () => import('@/features/landing/LandingPage')
const auth = () => import('@/features/auth/pages')
const how = () => import('@/features/landing/HowPage')
const org = () => import('@/features/orgs/OrgPages')
const docs = () => import('@/features/orgs/Docs')
const admin = () => import('@/features/admin/AdminPages')
const aid = () => import('@/features/aid/AidPage')
const pay = () => import('@/features/billing/Checkout')

const orgPage = (section: OrgSection, path: string, element: ReactNode): RouteObject => ({
  element: <RequireOrg section={section} />,
  children: [{ path: `/org/:orgId${path}`, element }],
})

/** The page of this address is asked for at once, not after the program has started: one round trip less. */
if (typeof location !== 'undefined') {
  const { pathname } = location
  if (pathname === '/') void landing()
  else if (pathname === '/business') void docs()
  else if (/^\/(login|register)$/.test(pathname)) void auth()
}

export const routes: RouteObject[] = [
  { element: <PublicLayout bare />, errorElement: <Crash />, children: [{ path: '/', element: page(landing, 'LandingPage') }] },
  {
    element: <PublicLayout />,
    errorElement: <Crash />,
    children: [
      {
        element: <GuestOnly />,
        children: [
          { path: '/login', element: page(auth, 'LoginPage') },
          { path: '/register', element: page(auth, 'RegisterPage') },
          { path: '/forgot-password', element: page(auth, 'ForgotPage') },
        ],
      },
      // Open to everyone: the link in the email decides whose account it is, whoever is signed in here.
      { element: <WithToken otherwise="/login" />, children: [{ path: '/verify-email', element: page(auth, 'VerifyPage') }] },
      { element: <WithToken otherwise="/forgot-password" />, children: [{ path: '/reset-password', element: page(auth, 'ResetPage') }] },
      { path: '/how-it-works', element: page(how, 'HowPage') },
      { path: '/business', element: page(docs, 'BusinessPage') },
      { path: '/privacy', element: page(how, 'PrivacyPage') },
    ],
  },
  {
    element: <AdaptiveLayout />,
    errorElement: <Crash />,
    children: [
      { path: '/radar', element: page(() => import('@/features/radar/RadarPage'), 'RadarPage') },
      { path: '/radar/:id', element: page(() => import('@/features/radar/CampaignPage'), 'CampaignPage') },
      { path: '/pricing', element: page(() => import('@/features/billing/PricingPage'), 'PricingPage') },
      { path: '/first-aid', element: page(aid, 'AidPage') },
      { path: '/first-aid/:scenario', element: page(aid, 'AidPlanPage') },
      { path: '/share', element: page(() => import('@/features/check/SharePage'), 'SharePage') },
      { path: '/forbidden', element: <Forbidden /> },
      { path: '*', element: <NotFound /> },
    ],
  },
  {
    element: <RequireUser />,
    errorElement: <Crash />,
    children: [
      {
        element: <AppLayout />,
        children: [
          { path: '/check', element: page(() => import('@/features/check/CheckPage'), 'CheckPage') },
          { path: '/history', element: page(() => import('@/features/check/HistoryPage'), 'HistoryPage') },
          { path: '/results/:id', element: page(() => import('@/features/check/ResultPage'), 'ResultPage') },
          { path: '/family', element: page(() => import('@/features/family/FamilyPage'), 'FamilyPage') },
          { path: '/invitations', element: page(() => import('@/features/family/InvitationsPage'), 'InvitationsPage') },
          { path: '/incidents/:id', element: page(() => import('@/features/aid/IncidentPage'), 'IncidentPage') },
          { path: '/notifications', element: page(() => import('@/features/settings/NotificationsPage'), 'NotificationsPage') },
          { path: '/settings/:tab?', element: page(() => import('@/features/settings/SettingsPage'), 'SettingsPage') },
          { path: '/checkout/:plan', element: page(pay, 'CheckoutPage') },
          { path: '/payments/:id', element: page(pay, 'PaymentPage') },
          { path: '/orgs/new', element: page(org, 'NewOrgPage') },
          orgPage('overview', '', page(org, 'OrgOverview')),
          orgPage('checks', '/checks', page(org, 'OrgChecks')),
          orgPage('keys', '/keys', page(org, 'OrgKeys')),
          orgPage('team', '/team', page(org, 'OrgTeam')),
          orgPage('billing', '/billing', page(org, 'OrgBilling')),
          orgPage('settings', '/settings', page(org, 'OrgSettings')),
          orgPage('docs', '/docs', page(docs, 'OrgDocs')),
          orgPage(
            'live',
            '/live',
            page(() => import('@/features/orgs/LiveDemo'), 'OrgLive'),
          ),
          orgPage(
            'alerts',
            '/alerts',
            page(() => import('@/features/orgs/Alerts'), 'OrgAlerts'),
          ),
          orgPage(
            'simulator',
            '/simulator',
            page(() => import('@/features/orgs/Simulator'), 'OrgSimulator'),
          ),
        ],
      },
    ],
  },
  {
    element: <RequireUser role="MODERATOR" />,
    errorElement: <Crash />,
    children: [
      {
        element: <AppLayout />,
        children: [
          { path: '/admin', element: page(admin, 'AdminCampaigns') },
          { path: '/admin/campaigns/:id', element: page(admin, 'AdminCampaign') },
          { path: '/admin/reports', element: page(admin, 'AdminReports') },
          { path: '/admin/disputes', element: page(admin, 'AdminDisputes') },
          { path: '/admin/indicators', element: page(admin, 'AdminIndicators') },
          { path: '/admin/audit', element: page(admin, 'AdminAudit') },
        ],
      },
    ],
  },
  {
    element: <RequireUser role="ADMIN" />,
    errorElement: <Crash />,
    children: [
      {
        element: <AppLayout />,
        children: [
          { path: '/admin/people', element: page(admin, 'AdminPeople') },
          { path: '/admin/system', element: page(admin, 'AdminSystem') },
        ],
      },
    ],
  },
]

function Crash() {
  return (
    <main className="p-8">
      <ErrorState error={undefined} retry={() => location.reload()} />
    </main>
  )
}
/** Last resort for failures outside the router. */
class Boundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  override state = { failed: false }
  static getDerivedStateFromError = () => ({ failed: true })
  override render() {
    return this.state.failed ? <Crash /> : this.props.children
  }
}
function Listeners() {
  useSignedOutListener()
  return null
}
export function Providers({ client, children }: { client: QueryClient; children: ReactNode }) {
  return (
    <QueryClientProvider client={client}>
      <Tooltip.Provider>
        <Boundary>
          <Listeners />
          {children}
        </Boundary>
        <Toaster />
      </Tooltip.Provider>
    </QueryClientProvider>
  )
}
export function App() {
  return (
    <Providers client={client}>
      <RouterProvider router={router} />
    </Providers>
  )
}
const client = createClient()
const router = createBrowserRouter(routes)
