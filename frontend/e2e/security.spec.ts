import { Client, demo, expect, newPerson, someone, test, unique } from './support'

test('nobody reaches another person’s or organization’s data', async ({ browser }) => {
  const a = await someone(browser)
  const b = await someone(browser)
  const s = await a.client.submit('A private message of mine')
  for (const [method, path, body] of [
    ['GET', `/api/v1/submissions/${s.id}`],
    ['DELETE', `/api/v1/submissions/${s.id}`],
    ['POST', `/api/v1/submissions/${s.id}/transcript`, { content: 'hello there' }],
    ['POST', '/api/v1/family/alerts', { submissionId: s.id, includeMessage: true }],
  ] as const)
    expect([403, 404, 409], `${method} ${path}`).toContain((await b.client.call(method, path, body)).status())

  const org = await a.client.ok<{ id: string }>('POST', '/api/v1/orgs', { name: `Org ${unique()}`, sector: 'BANK' })
  for (const path of ['', '/members', '/invitations', '/audit', '/keys', '/key-audit', '/usage', '/checks'])
    expect([403, 404, 405], path).toContain((await b.client.call('GET', `/api/v1/orgs/${org.id}${path}`)).status())
  expect([403, 404]).toContain((await b.client.call('GET', `/api/v1/billing?orgId=${org.id}`)).status())

  const payment = await a.client.ok<{ id: string }>('POST', '/api/v1/billing/checkout', {
    plan: 'FAMILY',
    idempotencyKey: `key-${unique()}`,
  })
  for (const path of ['', '/confirm', '/cancel'])
    expect([403, 404], path).toContain(
      (
        await b.client.call(
          path ? 'POST' : 'GET',
          `/api/v1/billing/payments/${payment.id}${path}`,
          path === '/confirm' ? { method: 'APPROVED' } : undefined,
        )
      ).status(),
    )
  const incident = await a.client.ok<{ id: string }>('POST', '/api/v1/incidents', { scenario: 'MONEY_SENT' })
  for (const path of ['', '/summary'])
    expect([403, 404]).toContain((await b.client.call('GET', `/api/v1/incidents/${incident.id}${path}`)).status())
})

test('administration is closed to everyone else', async ({ browser, page }) => {
  const citizen = await someone(browser)
  const moderator = await demo(browser, 'imane')
  for (const path of ['queue', 'campaigns', 'reports', 'disputes', 'indicators', 'users', 'orgs', 'health', 'ai'])
    expect([403, 404], path).toContain((await citizen.client.call('GET', `/api/v1/admin/${path}`)).status())
  expect((await moderator.client.call('GET', '/api/v1/admin/queue')).status()).toBe(200)
  expect((await moderator.client.call('GET', '/api/v1/admin/users')).status()).toBe(403)
  await citizen.page.goto('/admin')
  await expect(citizen.page).toHaveURL(/forbidden/)
  await page.goto('/admin')
  await expect(page).toHaveURL(/login/)
})

test('CSRF, internal routes, headers and cookies', async ({ context, request }) => {
  const client = new Client(context.request)
  await newPerson(client)
  const forged = await context.request.post('/api/v1/submissions/text', { data: { content: 'forged request' } })
  expect(forged.status()).toBe(403)
  expect((await forged.json()).error.code).toBe('CSRF_REJECTED')
  for (const path of ['/internal/login', '/api/internal/login', '/actuator/env', '/api/v1/../internal/login', '/api/actuator/health'])
    expect((await request.get(path)).headers()['content-type'] ?? '', path).not.toContain('json; internal')
  expect([401, 403, 404]).toContain((await request.get('/api/internal/login')).status())
  // Identity headers sent by a client mean nothing.
  const spoof = await request.get('/api/v1/submissions', {
    headers: { 'X-User-Id': '00000000-0000-0000-0000-000000000001', Authorization: 'Bearer abc' },
  })
  expect(spoof.status()).toBe(401)
  const cookie = (await context.cookies()).find((c) => c.name === 'FIQ_SESSION')!
  expect(cookie.httpOnly).toBe(true)
  expect(cookie.sameSite).toMatch(/Lax|Strict/)
  const page = await request.get('/')
  expect(page.headers()['content-security-policy']).toContain("script-src 'self';")
  expect(page.headers()['x-frame-options']).toBe('DENY')
})

test('errors share one envelope and never leak internals', async ({ context, request }) => {
  const client = new Client(context.request)
  await newPerson(client)
  const cases = [
    await client.call('POST', '/api/v1/submissions/text', { content: '' }),
    await client.call('POST', '/api/v1/submissions/text', { content: 'x'.repeat(5000) }),
    await client.call('GET', '/api/v1/submissions/not-a-uuid'),
    await client.call('GET', `/api/v1/submissions/${crypto.randomUUID()}`),
    await client.call('POST', '/api/v1/orgs', { name: 'Ok name', sector: 'NOPE' }),
    await request.get('/api/v1/notifications'),
  ]
  for (const r of cases) {
    expect(r.status()).toBeGreaterThanOrEqual(400)
    expect(r.status()).toBeLessThan(500)
    const { error } = await r.json()
    expect(error).toMatchObject({
      code: expect.any(String),
      messageKey: expect.any(String),
      message: expect.any(String),
      status: r.status(),
      traceId: expect.any(String),
    })
    expect(JSON.stringify(error)).not.toMatch(/exception|java\.|SQL|stack/i)
  }
  const ar = await (await client.call('POST', '/api/v1/submissions/text', { content: '' }, { 'Accept-Language': 'ar' })).json()
  expect(ar.error.message).toMatch(/[\u0600-\u06ff]/)
})

test('links to private addresses are never fetched', async ({ context }) => {
  const client = new Client(context.request)
  await newPerson(client)
  for (const url of [
    'http://127.0.0.1:8080/actuator',
    'http://169.254.169.254/latest/meta-data',
    'http://redis:6379/',
    'http://[::1]/',
    'http://2130706433/',
  ]) {
    const r = await client.call('POST', '/api/v1/submissions/url', { content: url }, { 'Idempotency-Key': crypto.randomUUID() })
    if (!r.ok()) {
      expect(r.status()).toBe(422)
      continue
    }
    const s = await client.settled((await r.json()).id)
    expect(s.status).toBe('COMPLETED')
    expect(JSON.stringify(s.analysis)).not.toMatch(/ami-id|readiness/)
  }
})

test('the security policy blocks nothing the pages need', async ({ page }) => {
  const blocked: string[] = []
  page.on('console', (m) => /Content Security Policy/.test(m.text()) && blocked.push(`${page.url()} ${m.text().slice(0, 160)}`))
  for (const route of ['/', '/login', '/radar', '/business']) {
    await page.goto(route)
    await page.evaluate(() => document.fonts.ready)
    await expect(page.locator('h1').first()).toBeVisible()
  }
  expect(blocked).toEqual([])
})
