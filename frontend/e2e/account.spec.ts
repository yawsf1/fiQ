import { Client, button, expect, heading, mail, newPerson, PASSWORD, test, unique } from './support'

test('register, confirm by email, sign in, sign out', async ({ page, request }) => {
  const email = `e2e-${unique()}@example.test`
  await page.goto('/')
  await page.getByRole('banner').getByRole('link', { name: 'Create an account' }).click()
  await page.getByLabel('Name', { exact: true }).fill('Amina Test')
  await page.getByLabel('Email', { exact: true }).fill(email)
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD)
  await button(page, 'Create my account').click()
  await expect(heading(page, 'Check your inbox')).toBeVisible()

  // Signing in before confirming is refused and offers a new link.
  await page.goto('/login')
  await page.getByLabel('Email', { exact: true }).fill(email)
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD)
  await button(page, 'Sign in').click()
  await expect(button(page, 'Send the link again')).toBeVisible()

  const { path, html } = await mail(request, email, /confirm|verify/i)
  expect(html).toMatch(/fiQ&nbsp;·&nbsp;فيق/)
  expect(html).not.toMatch(/src="https?:/) // nothing is loaded from outside, so opening it tells nobody
  await page.goto(path)
  await expect(heading(page, 'You are awake')).toBeVisible()
  await page.goto(path)
  await expect(heading(page, 'This link no longer works')).toBeVisible()

  await page.goto('/login')
  await page.getByLabel('Email', { exact: true }).fill(email)
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD)
  await button(page, 'Sign in').click()
  await expect(heading(page, 'Amina, what did you receive?')).toBeVisible()
  expect(await page.evaluate(() => document.cookie)).not.toContain('FIQ_SESSION')
  expect(await page.evaluate(() => JSON.stringify(localStorage))).not.toMatch(/token|session/i)

  await button(page, 'My account').click()
  await page.getByRole('menuitem', { name: 'Sign out' }).click()
  await page.goto('/history')
  await expect(page).toHaveURL(/\/login/)
})

test('wrong password, unknown address and weak password give clear answers', async ({ page }) => {
  await page.goto('/login')
  await button(page, 'Sign in').click()
  await expect(page.getByText('Fill in this field.')).toHaveCount(2)
  await page.getByLabel('Email', { exact: true }).fill('nobody-here@example.test')
  await page.getByLabel('Password', { exact: true }).fill('not the password')
  await button(page, 'Sign in').click()
  const message = page.getByRole('alert')
  await expect(message).toBeVisible()
  await expect(message).not.toContainText(/exist|unknown/i) // does not reveal which half was wrong

  await page.goto('/register')
  await page.getByLabel('Name', { exact: true }).fill('Weak')
  await page.getByLabel('Email', { exact: true }).fill(`e2e-${unique()}@example.test`)
  await page.getByLabel('Password', { exact: true }).fill('short')
  await button(page, 'Create my account').click()
  await expect(page.getByText(/Use between 10 and/)).toBeVisible()
  await page.getByLabel('Password', { exact: true }).fill('password123')
  await button(page, 'Create my account').click()
  await expect(page.getByText(/too easy to guess/)).toBeVisible()
})

test('reset a forgotten password; old sessions end', async ({ page, browser }) => {
  const other = await browser.newContext()
  const client = new Client(other.request)
  const { email } = await newPerson(client)
  await page.goto('/forgot-password')
  await page.getByLabel('Email', { exact: true }).fill(email)
  await button(page, 'Send the link').click()
  const { path } = await mail(client.http, email, /password/i)
  await page.goto(path)
  await page.getByLabel('New password', { exact: true }).fill('another good phrase 7')
  await page.locator('form button[type=submit]').click()
  await expect(heading(page, 'Password changed')).toBeVisible()
  expect((await client.call('GET', '/api/v1/submissions')).status()).toBe(401)
  await client.login(email, 'another good phrase 7')
  expect((await client.call('POST', '/api/v1/auth/login', { email, password: PASSWORD })).status()).toBe(401)
  await other.close()
})

test('an expired session returns to sign in, then back to the same page', async ({ page, context }) => {
  const client = new Client(context.request)
  const { email } = await newPerson(client)
  await page.goto('/settings')
  await expect(heading(page, 'Settings')).toBeVisible()
  await context.clearCookies({ name: 'FIQ_SESSION' })
  await page.getByRole('link', { name: 'History' }).first().click()
  await expect(page).toHaveURL(/\/login/)
  await page.getByLabel('Email', { exact: true }).fill(email)
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD)
  await button(page, 'Sign in').click()
  await expect(page).toHaveURL(/\/history/)
})

test('language, theme and name follow the account', async ({ page, context }) => {
  await newPerson(new Client(context.request), 'Before')
  await page.goto('/settings')
  await page.getByLabel('Name', { exact: true }).fill('After Change')
  await page.locator('form button[type=submit]').first().click()
  await expect(page.getByText('Saved').first()).toBeVisible()
  await page.getByRole('radio', { name: 'Dark' }).click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
  await page.getByRole('radio', { name: 'العربية' }).click()
  await expect(page.locator('html')).toHaveAttribute('dir', 'rtl')
  await page.reload()
  await expect(page.locator('html')).toHaveAttribute('dir', 'rtl')
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
  await expect(page.getByRole('heading', { name: 'الإعدادات' })).toBeVisible()
})

test('signed-in people never see the pages for guests', async ({ page, context }) => {
  const client = new Client(context.request)
  await newPerson(client)
  for (const path of ['/login', '/register', '/forgot-password']) {
    await page.goto(path)
    await expect(page).toHaveURL(/\/check$/)
  }
  // The server agrees, whatever the page does.
  const body = { name: 'Again', email: `e2e-${unique()}@example.test`, password: PASSWORD, language: 'en' }
  expect((await client.call('POST', '/api/v1/public/identity/register', body)).status()).toBe(403)
})
