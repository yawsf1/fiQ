import { render } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider, type RouteObject } from 'react-router'
import { vi } from 'vitest'
import { createClient, Providers, routes } from '@/app/App'

export const bootstrap = (roles: string[] | null, demo = false) => ({
  me: roles && {
    user: { id: 'u1', email: 'u1@example.test', name: 'Unit Person', roles },
    account: { plan: 'FREE', language: 'en', organizations: [], invitations: 0, family: false, contribute: true, region: null },
    unread: 0,
  },
  guests: false,
  link: null as string | null,
  oidc: null as 'GOOGLE' | 'OTHER' | null,
  demo,
})
export const failure = (status: number, code: string, messageKey: string, extra: object = {}) =>
  Response.json(
    { success: false, error: { code, messageKey, status, params: {}, fieldErrors: [], traceId: 'abcdef1234567890', ...extra } },
    { status },
  )

type Reply = unknown | ((init: RequestInit) => unknown)
/** Answers `METHOD /path` (query ignored). Anything not listed fails the way a missing endpoint would. */
export function backend(replies: Record<string, Reply>) {
  const calls: { key: string; init: RequestInit }[] = []
  vi.stubGlobal('fetch', async (url: string, init: RequestInit = {}) => {
    const key = `${init.method ?? 'GET'} ${url.split('?')[0]}`
    calls.push({ key, init })
    if (!(key in replies)) return failure(404, 'NOT_FOUND', 'error.notFound')
    const reply = replies[key]
    const value = typeof reply === 'function' ? await reply(init) : reply
    return value instanceof Response ? value.clone() : Response.json(value)
  })
  return calls
}

export function visit(path: string, table: RouteObject[] = routes) {
  const router = createMemoryRouter(table, { initialEntries: [path] })
  const client = createClient()
  client.setDefaultOptions({ queries: { ...client.getDefaultOptions().queries, retry: false } })
  render(
    <Providers client={client}>
      <RouterProvider router={router} />
    </Providers>,
  )
  return { router, client, user: userEvent.setup() }
}
