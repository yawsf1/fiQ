import { button, expect, test } from './support'

test('a message shared from another app is checked without another gesture', async ({ page }) => {
  await page.goto('/')
  await page.evaluate(async () => {
    await navigator.serviceWorker.ready
    if (!navigator.serviceWorker.controller) await new Promise((r) => navigator.serviceWorker.addEventListener('controllerchange', r))
  })
  // What Android does when someone presses Share, then fiQ.
  await page.evaluate(() => {
    const form = document.createElement('form')
    form.method = 'POST'
    form.action = '/share'
    form.enctype = 'multipart/form-data'
    const text = document.createElement('input')
    text.name = 'text'
    text.value = 'Votre colis est bloqué, payez 25 DH de frais ici http://colis-ma.example.top'
    form.append(text)
    document.body.append(form)
    form.submit()
  })
  await expect(page.getByText('This looks like a scam')).toBeVisible({ timeout: 20_000 })
  await expect(page.getByText('Do not pay', { exact: true })).toBeVisible()
  expect(await page.evaluate(async () => (await (await caches.open('fiq-share')).keys()).length)).toBe(0)
  await page.goto('/share')
  await expect(page.getByRole('heading', { name: 'Nothing arrived' })).toBeVisible()
})

test.describe('in Darija', () => {
  test.use({ lang: 'ary' })

  test('a guest enters with one press, gets an answer and keeps a history', async ({ page }) => {
    await page.goto('/login')
    await button(page, 'جرب بلا حساب').click()
    await expect(page).toHaveURL(/\/check/)
    await page.locator('textarea').fill('خويا صيفط ليا داك الكود اللي وصلك راه دخلت نمرتك بالغلط')
    await page.locator('form button[type=submit]').click()
    await expect(page).toHaveURL(/\/results\//)
    await expect(page.getByText('هادا باين نصب')).toBeVisible({ timeout: 20_000 })
    await page.goto('/history')
    await expect(page.getByText('صيفط ليا داك الكود')).toBeVisible()
  })
})

test('the published figures name their source, and the half hour plays', async ({ page }) => {
  await page.goto('/')
  const section = page.getByRole('region', { name: 'This is happening in Morocco, now' })
  await section.getByText('100 scams, followed for 30 minutes').scrollIntoViewIfNeeded()
  await expect(section.getByText('30:00')).toBeVisible({ timeout: 15_000 })
  for (const source of ['TelQuel', 'Kaspersky', 'Le Matin', 'Le360'])
    await expect(section.getByRole('link', { name: new RegExp(source) }).first()).toHaveAttribute('href', /^https:/)
})
