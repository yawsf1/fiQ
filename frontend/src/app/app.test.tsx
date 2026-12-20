import { cleanup, screen, waitFor } from '@testing-library/react'
import { matchPath } from 'react-router'
import { describe, expect, it } from 'vitest'
import { setLanguage } from '@/lib/i18n'
import { routes } from './App'
import { backend, bootstrap, failure, visit } from '@/test-utils'

const SESSION = 'GET /api/v1/auth/session'

describe('who may see what', () => {
  it('sends a visitor to sign in, then back to the page they wanted', async () => {
    let signedIn = false
    backend({
      [SESSION]: () => bootstrap(signedIn ? ['USER'] : null),
      'POST /api/v1/auth/login': () => {
        signedIn = true
        return {}
      },
    })
    const { router, user } = visit('/history?risk=HIGH')
    await screen.findByRole('heading', { name: 'Sign in' }, { timeout: 5000 })
    await user.type(screen.getByLabelText('Email'), 'a@b.test')
    await user.type(screen.getByLabelText('Password'), 'anything at all')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    await waitFor(() => expect(router.state.location.pathname + router.state.location.search).toBe('/history?risk=HIGH'))
  })

  it('keeps ordinary members out of moderation', async () => {
    backend({ [SESSION]: bootstrap(['USER']) })
    const { router } = visit('/admin')
    await waitFor(() => expect(router.state.location.pathname).toBe('/forbidden'))
  })

  it('keeps moderators out of administration', async () => {
    backend({ [SESSION]: bootstrap(['USER', 'MODERATOR']) })
    const { router } = visit('/admin/people')
    await waitFor(() => expect(router.state.location.pathname).toBe('/forbidden'))
  })

  it('never follows a sign-in redirect to another site', async () => {
    backend({ [SESSION]: bootstrap(['USER']) })
    const { router } = visit('/login?next=//evil.example')
    await waitFor(() => expect(router.state.location.pathname).toBe('/check'))
  })

  it('returns to sign in when the session has ended', async () => {
    backend({ [SESSION]: bootstrap(['USER']), 'GET /api/v1/submissions': failure(401, 'UNAUTHENTICATED', 'error.unauthenticated') })
    const { router } = visit('/history')
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'))
  })
})

/** The whole map of who may open what. A new route without a rule here fails the last test. */
describe('every route and every kind of visitor', () => {
  const org = (id: string, role: string) => ({ id, name: id, sector: 'BANK', plan: 'GROWTH', role })
  const session = (roles: string[] | null, role?: string) => {
    const b = bootstrap(roles)
    if (b.me && role) b.me.account = { ...b.me.account, organizations: ['b1', 'b2', 'b3', 'b4'].map((id) => org(id, role)) as never }
    return b
  }
  const GUEST = ['/login', '/register', '/forgot-password']
  const OPEN = [
    '/',
    '/how-it-works',
    '/business',
    '/privacy',
    '/radar',
    '/share',
    '/radar/x',
    '/pricing',
    '/first-aid',
    '/first-aid/MONEY_SENT',
    '/forbidden',
  ]
  const MEMBER = [
    ['/check', '/history', '/results/x', '/family', '/invitations', '/incidents/x', '/notifications', '/settings', '/orgs/new'],
    ['/checkout/FAMILY', '/payments/x'],
  ].flat()
  const MODERATOR = ['/admin', '/admin/campaigns/x', '/admin/reports', '/admin/disputes', '/admin/indicators', '/admin/audit']
  const ADMIN = ['/admin/people', '/admin/system']
  const ORG: Record<string, string[]> = {
    '': ['OWNER', 'ADMIN', 'ANALYST', 'DEVELOPER', 'VIEWER'],
    '/alerts': ['OWNER', 'ADMIN', 'ANALYST', 'DEVELOPER', 'VIEWER'],
    '/checks': ['OWNER', 'ADMIN', 'ANALYST', 'DEVELOPER', 'VIEWER'],
    '/docs': ['OWNER', 'ADMIN', 'ANALYST', 'DEVELOPER', 'VIEWER'],
    '/team': ['OWNER', 'ADMIN', 'ANALYST', 'DEVELOPER', 'VIEWER'],
    '/live': ['OWNER', 'ADMIN', 'ANALYST'],
    '/simulator': ['OWNER', 'ADMIN', 'ANALYST'],
    '/keys': ['OWNER', 'ADMIN', 'DEVELOPER'],
    '/billing': ['OWNER', 'ADMIN'],
    '/settings': ['OWNER', 'ADMIN'],
  }
  /** Where a visit ends. Pages stay empty here (every other call answers 404): only the door is tested. */
  const landsOn = async (path: string, boot: ReturnType<typeof bootstrap>) => {
    backend({ [SESSION]: boot })
    const { router } = visit(path)
    await waitFor(() => expect(document.querySelector('h1, [role="alert"], [role="status"], form')).not.toBeNull())
    await new Promise((r) => setTimeout(r, 30))
    const end = router.state.location.pathname
    const refused = end === '/forbidden' || document.querySelector('h1')?.textContent === 'This door is not yours'
    cleanup()
    return { end, refused }
  }

  it('a guest reads public pages and is asked to sign in everywhere else', async () => {
    for (const p of [...OPEN, ...GUEST]) expect((await landsOn(p, session(null))).end, p).toBe(p)
    for (const p of [...MEMBER, ...MODERATOR, ...ADMIN, ...Object.keys(ORG).map((s) => `/org/b1${s}`)])
      expect((await landsOn(p, session(null))).end, p).toBe('/login')
  }, 30_000)

  it('a member never sees the pages for guests, nor staff pages', async () => {
    for (const p of GUEST) expect((await landsOn(p, session(['USER']))).end, p).toBe('/check')
    for (const p of MEMBER) expect((await landsOn(p, session(['USER']))).end, p).toBe(p)
    for (const p of [...MODERATOR, ...ADMIN]) expect((await landsOn(p, session(['USER']))).refused, p).toBe(true)
    for (const p of ADMIN) expect((await landsOn(p, session(['USER', 'MODERATOR']))).refused, p).toBe(true)
    for (const p of [...MODERATOR, ...ADMIN]) expect((await landsOn(p, session(['USER', 'MODERATOR', 'ADMIN']))).refused, p).toBe(false)
  }, 30_000)

  it.each(['OWNER', 'ADMIN', 'ANALYST', 'DEVELOPER', 'VIEWER'])(
    'a bank %s opens exactly the sections of that role',
    async (role) => {
      for (const [section, allowed] of Object.entries(ORG))
        expect((await landsOn(`/org/b1${section}`, session(['USER'], role))).refused, section).toBe(!allowed.includes(role))
    },
    30_000,
  )

  it('someone else’s organisation is refused, whatever the section', async () => {
    for (const s of Object.keys(ORG)) expect((await landsOn(`/org/other${s}`, session(['USER'], 'OWNER'))).refused, s).toBe(true)
  }, 30_000)

  it('links from an email need their token', async () => {
    expect((await landsOn('/verify-email', session(null))).end).toBe('/login')
    expect((await landsOn('/reset-password', session(null))).end).toBe('/forgot-password')
    expect((await landsOn('/reset-password?token=x', session(null))).end).toBe('/reset-password')
    expect((await landsOn('/reset-password?token=x', session(['USER']))).end).toBe('/reset-password')
  })

  it('an outage is not a sign-out', async () => {
    backend({ [SESSION]: failure(503, 'SERVICE_UNAVAILABLE', 'error.serviceUnavailable') })
    const { router } = visit('/history')
    expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/history')
  })

  it('has no route without a rule', () => {
    const paths = (r: typeof routes): string[] =>
      r.flatMap((x) => [...(x.path ? [x.path] : []), ...paths((x.children ?? []) as typeof routes)])
    const known = [
      ...OPEN,
      ...GUEST,
      ...MEMBER,
      ...MODERATOR,
      ...ADMIN,
      ...Object.keys(ORG).map((s) => `/org/b1${s}`),
      '/verify-email',
      '/reset-password',
      '/nothing',
    ]
    for (const p of paths(routes))
      expect(
        known.some((k) => p === '*' || matchPath(p, k)),
        p,
      ).toBe(true)
  })
})

describe('pages', () => {
  it('names an unknown address', async () => {
    backend({ [SESSION]: bootstrap(null) })
    visit('/nothing-here')
    expect(await screen.findByRole('heading', { level: 1 })).toBeInTheDocument()
  })

  it.each([
    ['en', 'ltr'],
    ['fr', 'ltr'],
    ['ar', 'rtl'],
    ['ary', 'rtl'],
  ] as const)('reads in %s with direction %s', async (language, dir) => {
    backend({ [SESSION]: bootstrap(null) })
    await setLanguage(language)
    visit('/login')
    await screen.findByRole('heading', { level: 1 })
    expect(document.documentElement).toHaveAttribute('dir', dir)
    expect(document.documentElement.lang).toBe(language)
    // A missing translation shows up as its key.
    expect(document.body.textContent).not.toMatch(/\b(auth|nav|common|error|validation)\.[a-z]+[A-Za-z.]*/)
  })
})

describe('sign-in form', () => {
  const open = async (reply: unknown) => {
    const calls = backend({ [SESSION]: bootstrap(null), 'POST /api/v1/auth/login': reply })
    const page = visit('/login')
    await screen.findByRole('heading', { name: 'Sign in' })
    return { ...page, calls }
  }

  it('checks fields before calling the server', async () => {
    const { user, calls } = await open({})
    await user.type(screen.getByLabelText('Email'), 'not-an-address')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByLabelText('Email')).toHaveAttribute('aria-invalid', 'true')
    expect(calls.some((c) => c.key.startsWith('POST'))).toBe(false)
  })

  it('checks while typing, after a pause, and forgives at once', async () => {
    const { user } = await open({})
    const email = screen.getByLabelText('Email')
    await user.type(email, 'not-an-address')
    expect(email).not.toHaveAttribute('aria-invalid') // not in the middle of a word
    await waitFor(() => expect(email).toHaveAttribute('aria-invalid', 'true'), { timeout: 2000 })
    await user.type(email, '@b.test')
    await waitFor(() => expect(email).not.toHaveAttribute('aria-invalid'))
  })

  it('counts down when there were too many tries', async () => {
    const { user } = await open(failure(429, 'RATE_LIMITED', 'error.rateLimited', { params: { retryAfter: 2 } }))
    await user.type(screen.getByLabelText('Email'), 'a@b.test')
    await user.type(screen.getByLabelText('Password'), 'anything')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(/2 seconds/)
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull(), { timeout: 4000 })
  })

  it('offers Google by name only when it is Google', async () => {
    backend({ [SESSION]: { ...bootstrap(null), oidc: 'GOOGLE' } })
    visit('/login')
    expect(await screen.findByRole('link', { name: 'Continue with Google' })).toBeInTheDocument()
  })

  it('shows a refusal once, in words', async () => {
    const { user } = await open(failure(401, 'INVALID_CREDENTIALS', 'error.invalidCredentials'))
    await user.type(screen.getByLabelText('Email'), 'a@b.test')
    await user.type(screen.getByLabelText('Password'), 'wrong')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    const alerts = await screen.findAllByRole('alert')
    expect(alerts).toHaveLength(1)
    expect(alerts[0]!.textContent).not.toContain('error.')
  })

  it('puts a server-side field error on its field', async () => {
    const { user } = await open(
      failure(422, 'VALIDATION_ERROR', 'error.validation', {
        fieldErrors: [{ field: 'email', code: 'INVALID', messageKey: 'validation.email', params: {} }],
      }),
    )
    await user.type(screen.getByLabelText('Email'), 'a@b.test')
    await user.type(screen.getByLabelText('Password'), 'wrong')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    await waitFor(() => expect(screen.getByLabelText('Email')).toHaveAttribute('aria-invalid', 'true'))
    expect(screen.getByLabelText('Email')).toHaveAccessibleDescription()
  })

  it('explains a lost connection', async () => {
    const { user } = await open(() => {
      throw new TypeError('Failed to fetch')
    })
    await user.type(screen.getByLabelText('Email'), 'a@b.test')
    await user.type(screen.getByLabelText('Password'), 'anything')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(/connection/i)
  })
})
