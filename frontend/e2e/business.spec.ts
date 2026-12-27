import { Client, button, demo, expect, heading, mail, newPerson, someone, test, unique } from './support'

const REPORTED = '999780000000000000001754'
const CLEAN = '999780000000000000009902'

test('organization: create, invite, key, API call, usage, revoke', async ({ browser, request }) => {
  const owner = await someone(browser, 'Olga Owner')
  const p = owner.page
  const name = `Bank ${unique()}`
  await p.goto('/orgs/new')
  await p.getByLabel('Name', { exact: true }).fill(name)
  await button(p, 'Create the organization').click()
  await expect(heading(p, name)).toBeVisible()
  const org = p.url().match(/org\/([0-9a-f-]+)/)![1]

  const dev = await someone(browser, 'Dina Dev')
  await p.getByRole('link', { name: 'Team' }).click()
  await button(p, 'Invite someone').click()
  await p.getByRole('dialog').getByLabel('Email', { exact: true }).fill(dev.email)
  await p.getByRole('dialog').getByRole('combobox').click()
  await p.getByRole('option', { name: 'Developer' }).click()
  await button(p, 'Send the invitation').click()
  await expect(p.getByText(dev.email)).toBeVisible()
  const { path } = await mail(request, dev.email, /invit/i)
  await dev.page.goto(path)
  await button(dev.page, 'Accept').click()
  await expect(dev.page.getByText('No invitation waiting')).toBeVisible()

  // The developer manages keys but not people or money, on the server too.
  await dev.page.goto(`/org/${org}/keys`)
  await button(dev.page, 'Create a key').click()
  await dev.page.getByLabel('Key name').fill('Payments test')
  await dev.page.getByRole('dialog').locator('button[type=submit]').click()
  await expect(heading(dev.page, 'Your key is ready')).toBeVisible()
  const secret = (await dev.page.getByRole('dialog').getByText(/^fiq_/).first().textContent())!.trim()
  await button(dev.page, 'I have stored it').click()
  expect((await dev.client.call('POST', `/api/v1/orgs/${org}/invitations`, { email: 'x@example.test', role: 'VIEWER' })).status()).toBe(403)
  expect(
    (await dev.client.call('POST', '/api/v1/billing/checkout', { plan: 'STARTER', orgId: org, idempotencyKey: unique() })).status(),
  ).toBe(403)

  const assess = (rib: string) =>
    request.post('/api/trust/v1/transactions/assess', { headers: { 'X-API-Key': secret }, data: { beneficiaryRib: rib, amountMad: 900 } })
  const bad = await (await assess(REPORTED)).json()
  expect(bad.decision).not.toBe('ALLOW')
  expect(bad.beneficiary).not.toContain('1754000')
  expect(bad.reasons.length).toBeGreaterThan(0)
  expect((await (await assess(CLEAN)).json()).decision).toBe('ALLOW')
  const invalid = await assess('123')
  expect(invalid.status()).toBe(422)
  expect((await request.post('/api/trust/v1/checks', { data: { type: 'PHONE', value: '0600000023' } })).status()).toBe(401)

  await p.goto(`/org/${org}/checks`)
  await expect(p.getByRole('row')).toHaveCount(3, { timeout: 15_000 })
  await expect(p.getByText(REPORTED)).toHaveCount(0)
  await p.goto(`/org/${org}/keys`)
  await button(p, 'Revoke').click()
  await p.getByRole('dialog').getByRole('button', { name: 'Revoke' }).click()
  await expect(p.getByText('Revoked', { exact: true })).toBeVisible()
  expect((await assess(CLEAN)).status()).toBe(401)
})

test('the bank simulator calls the real API', async ({ browser }) => {
  const { page } = await demo(browser, 'yassir')
  await page.goto('/check')
  const org = await page.evaluate(async () => (await (await fetch('/api/v1/auth/session')).json()).me.account.organizations[0].id)
  await page.goto(`/org/${org}/simulator`)
  const call = page.waitForResponse('**/api/trust/v1/transactions/assess')
  await button(page, 'Send the money').click()
  const answer = await (await call).json()
  expect(['WARN', 'HOLD']).toContain(answer.decision)
  await expect(page.getByText(answer.decision === 'HOLD' ? 'Transfer paused' : 'Do you know this person?')).toBeVisible()
  await page.goto(`/org/${org}/simulator`)
  await page.getByRole('button', { name: /My landlord/ }).click()
  await button(page, 'Send the money').click()
  await expect(heading(page, 'Transfer sent')).toBeVisible()
})

test('pay: refused, retried, cancelled, kept, refunded', async ({ page, context }) => {
  const client = new Client(context.request)
  await newPerson(client)
  const entitled = async () =>
    (await client.ok<{ entitlements: { plan: string; dailyChecks: number } }>('GET', '/api/v1/account/overview')).entitlements
  expect((await entitled()).dailyChecks).toBe(20)
  await page.goto('/pricing?for=people')
  await page.getByRole('link', { name: 'Choose' }).click()
  await button(page, 'Continue to payment').click()
  await page.getByRole('radio', { name: /The card is refused/ }).click()
  await button(page, /^Pay/).click()
  await expect(heading(page, 'Payment refused')).toBeVisible({ timeout: 15_000 })
  expect((await entitled()).plan).toBe('FREE')
  await page.getByRole('link', { name: 'Try again' }).click()
  await button(page, 'Continue to payment').click()
  await button(page, /^Pay/).click()
  await expect(heading(page, 'Payment accepted')).toBeVisible({ timeout: 15_000 })
  expect(await entitled()).toMatchObject({ plan: 'FAMILY', dailyChecks: 200 })

  await page.getByRole('link', { name: 'See my plan' }).click()
  await button(page, 'Cancel the plan').click()
  await page.getByRole('dialog').getByRole('button', { name: 'Cancel the plan' }).click()
  await expect(page.getByText(/You will not be charged again/)).toBeVisible()
  expect((await entitled()).plan).toBe('FAMILY') // paid until the end of the period
  await button(page, 'Keep my plan').click()
  await expect(page.getByText(/Renews on/)).toBeVisible()
  await button(page, 'Refund').click()
  await page.getByRole('dialog').getByRole('button', { name: 'Refund' }).click()
  await expect(page.getByText('Refunded').first()).toBeVisible()
  expect((await entitled()).plan).toBe('FREE')
})

test('four banks, one account: a warning without any report, then a pause and alerts', async ({ browser }) => {
  test.setTimeout(90_000)
  const { page, client } = await demo(browser, 'nadia')
  await page.goto('/check')
  const orgs = await page.evaluate(async () => (await (await fetch('/api/v1/auth/session')).json()).me.account.organizations)
  const bank = orgs.find((o: { name: string }) => o.name.startsWith('Banque Atlas'))
  await page.goto(`/org/${bank.id}/live`)
  const before = await client.ok<{ payments: number; warned: number; held: number }>('GET', '/api/v1/public/network')
  const log = page.getByRole('list', { name: 'What happened' }).getByRole('listitem')
  const pay = page.getByRole('button', { name: 'Pay', exact: true })
  for (let i = 0; i < 3; i++) {
    await pay.nth(i).click()
    await expect(log).toHaveCount(i + 1)
    await expect(log.first()).toContainText('No known risk')
  }
  // The customer of the fourth bank can be changed on stage, like everything else here.
  await page.getByLabel(/^Customer of Dirham Pay/).fill('Someone in the room')
  await pay.nth(3).click()
  await expect(log).toHaveCount(4)
  await expect(log.first()).toContainText('Someone in the room')
  await expect(log.first()).toContainText('fiQ asks to check first')
  await expect(page.getByText(/3 strangers at 3 banks paid this new account/)).toBeVisible()

  await button(page, 'Report it').click()
  await expect(page.getByText(/4 banks now know/)).toBeVisible({ timeout: 25_000 })
  await pay.nth(3).click()
  await expect(log.first()).toContainText('advises pausing')
  await expect
    .poll(async () => (await client.ok<{ held: number }>('GET', '/api/v1/public/network')).held, { timeout: 10_000 })
    .toBeGreaterThan(before.held)

  await page.goto(`/org/${bank.id}/alerts`)
  const row = page.getByRole('row').nth(1)
  await expect(row).toContainText('1,200')
  const account = (await row.locator('bdi').first().textContent())!
  await row.getByRole('button', { name: 'Mark as handled' }).click()
  await page.getByRole('menuitem', { name: 'Customer called' }).click()
  await expect(page.getByText(account)).toHaveCount(0)
  await page.getByRole('radio', { name: 'All' }).click()
  await expect(page.getByRole('row').filter({ hasText: account })).toContainText('Customer called')
  await page.goto('/notifications')
  await expect(page.getByText(/paid an account that is now dangerous/).first()).toBeVisible({ timeout: 15_000 })
})
