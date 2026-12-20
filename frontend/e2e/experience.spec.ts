import AxeBuilder from '@axe-core/playwright'
import type { Page } from '@playwright/test'
import { demo, expect, heading, prepare, test } from './support'

const PUBLIC = [
  '/',
  '/how-it-works',
  '/privacy',
  '/radar',
  '/pricing',
  '/business',
  '/first-aid',
  '/first-aid/CODE_SHARED',
  '/login',
  '/register',
  '/forgot-password',
  '/nowhere',
]
const PERSONAL = [
  '/check',
  '/history',
  '/family',
  '/settings',
  '/settings/security',
  '/settings/billing',
  '/notifications',
  '/invitations',
  '/checkout/FAMILY',
]

async function healthy(page: Page, route: string) {
  await page.goto(route)
  await expect(page.locator('h1').first()).toBeVisible()
  await expect(page.locator('[aria-busy=true]')).toHaveCount(0)
  const { overflow, keys } = await page.evaluate(() => ({
    overflow: document.documentElement.scrollWidth - window.innerWidth,
    keys: (document.querySelector('main')?.innerText ?? '').match(
      /\b(common|nav|landing|auth|org|risk|signal|action|admin|billing|plan|validation|live|alerts|figures|scene|story|radar)\.[a-zA-Z_.]+/g,
    ),
  }))
  expect(overflow, `${route} scrolls sideways`).toBeLessThanOrEqual(0)
  expect(keys, `${route} shows raw keys`).toBeNull()
}
async function accessible(page: Page, route: string) {
  const { violations } = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()
  expect(
    violations.map(
      (v) =>
        `${route} ${v.id}: ${v.nodes
          .slice(0, 3)
          .map((n) => n.target.join(' '))
          .join(' | ')}`,
    ),
  ).toEqual([])
}

for (const [lang, theme, width] of [
  ['en', 'light', 1280],
  ['fr', 'dark', 1280],
  ['ar', 'light', 1280],
  ['ar', 'dark', 360],
  ['ary', 'light', 390],
  ['fr', 'light', 360],
  ['en', 'light', 768],
] as const) {
  test(`public pages hold in ${lang}, ${theme}, ${width}px`, async ({ browser }) => {
    const context = await browser.newContext({ viewport: { width, height: 800 }, reducedMotion: 'reduce' })
    const page = await context.newPage()
    await prepare(page, lang)
    await page.addInitScript((t) => localStorage.setItem('fiq-theme', t), theme)
    for (const route of PUBLIC) {
      await healthy(page, route)
      await accessible(page, route)
    }
    await expect(page.locator('html')).toHaveAttribute('dir', lang.startsWith('ar') ? 'rtl' : 'ltr')
    await context.close()
  })
}

for (const [who, width] of [
  ['salma', 1280],
  ['salma', 360],
  ['yassir', 360],
  ['nadia', 1280],
  ['nadia', 360],
  ['admin', 1280],
  ['admin', 360],
] as const) {
  test(`signed-in pages hold for ${who} at ${width}px`, async ({ browser }) => {
    test.setTimeout(90_000)
    const { page } = await demo(browser, who)
    await page.setViewportSize({ width, height: 800 })
    await page.emulateMedia({ reducedMotion: 'reduce', colorScheme: width === 360 ? 'dark' : 'light' })
    let routes = PERSONAL
    if (who === 'yassir' || who === 'nadia') {
      await page.goto('/check')
      const id = await page.evaluate(async () => (await (await fetch('/api/v1/auth/session')).json()).me.account.organizations.at(-1).id)
      routes = [
        '',
        '/checks',
        '/simulator',
        '/keys',
        '/docs',
        '/team',
        '/billing',
        '/settings',
        '/alerts',
        ...(who === 'nadia' ? ['/live'] : []),
      ]
        .map((r) => `/org/${id}${r}`)
        .concat('/orgs/new')
    }
    if (who === 'admin') routes = ['', '/reports', '/disputes', '/indicators', '/audit', '/people', '/system'].map((r) => `/admin${r}`)
    for (const route of routes) {
      await healthy(page, route)
      await accessible(page, route)
    }
  })
}

test('the neighbourhood wakes up, by mouse or keyboard', async ({ page }) => {
  await page.goto('/')
  const report = page.getByRole('button', { name: 'Report it' })
  for (let i = 0; i < 3; i++) await report.press('Enter')
  await expect(page.getByText(/Three independent reports/)).toBeVisible()
  await page.getByRole('button', { name: 'Put them back to sleep' }).click()
  await expect(page.getByText(/Everyone is asleep/)).toBeVisible()
})

test('Ctrl K finds pages and campaigns', async ({ browser }) => {
  const { page } = await demo(browser, 'salma')
  await page.goto('/radar')
  await expect(heading(page, 'What is going around')).toBeVisible()
  await page.keyboard.press('Control+k')
  await expect(page.getByRole('combobox', { name: 'Search' })).toBeFocused()
  await page.keyboard.type('pric')
  await expect(page.getByRole('option').first()).toHaveText(/Pricing/)
  await page.keyboard.press('Enter')
  await expect(page).toHaveURL(/pricing/)
})

test('the radar says when the service does not answer, and recovers', async ({ page }) => {
  await page.route('**/api/v1/public/radar*', (r) => r.fulfill({ status: 503, contentType: 'text/html', body: '<h1>down</h1>' }))
  await page.goto('/radar')
  await expect(page.getByRole('button', { name: 'Try again' }).first()).toBeVisible({ timeout: 20_000 })
  await page.unroute('**/api/v1/public/radar*')
  await page.getByRole('button', { name: 'Try again' }).first().click()
  await expect(page.getByText('Casablanca-Settat').first()).toBeVisible()
})

test('language and theme are two separate buttons, and the radar covers three years', async ({ page }) => {
  await page.emulateMedia({ colorScheme: 'light' })
  await page.goto('/radar')
  await page.getByRole('button', { name: 'Dark mode' }).click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
  await page.getByRole('button', { name: 'Light mode' }).click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'light')
  await page.getByRole('radio', { name: '3 years' }).click()
  await expect(page).toHaveURL(/days=1095/)
  const figure = page.getByText('Reports in this period').locator('..')
  await expect(figure).toContainText(/\d{3},\d{3}/)
  await page.getByRole('button', { name: 'Language' }).click()
  await page.getByRole('menuitem', { name: 'العربية' }).click()
  await expect(page.locator('html')).toHaveAttribute('dir', 'rtl')
})
