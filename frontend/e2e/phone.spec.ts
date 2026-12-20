import { demo, expect, heading, prepare, test } from './support'

const PHONE = { width: 360, height: 740 }
const NOTES = `Compte rendu de la réunion du site. Page d'accueil : le client veut un bouton plus visible.
La page de connexion garde l'e-mail et le mot de passe, avec un lien pour le réinitialiser.
Le tableau de bord affiche les commandes et les factures. On ajoute un export PDF.
Il faut finir les tests avant demain soir et préparer la démonstration pour le professeur.`

test('the logo always leads to the front page', async ({ browser }) => {
  for (const who of ['salma', 'nadia', 'admin'] as const) {
    const { page } = await demo(browser, who)
    await page.setViewportSize(PHONE)
    await page.goto('/history')
    await page.locator('header').getByRole('link', { name: /^fiQ/ }).click()
    await expect(page).toHaveURL(/\/$/)
    await page.goto('/how-it-works')
    await page.locator('footer').getByRole('link', { name: /^fiQ/ }).click()
    await expect(page).toHaveURL(/\/$/)
    await page.context().close()
  }
})

test('someone signed in is not asked to create an account', async ({ browser, page }) => {
  await prepare(page, 'en')
  await page.goto('/')
  await expect(page.getByRole('link', { name: 'Create a free account' })).toBeVisible()
  const { page: mine } = await demo(browser, 'salma')
  await mine.goto('/')
  await expect(mine.getByText('Be the one who wakes the others.')).toBeVisible()
  await expect(mine.getByRole('link', { name: 'Create a free account' })).toHaveCount(0)
})

test('on a phone every section and setting is within reach', async ({ browser }) => {
  const { page } = await demo(browser, 'nadia')
  await page.setViewportSize(PHONE)
  await page.goto('/check')
  const id = await page.evaluate(async () => (await (await fetch('/api/v1/auth/session')).json()).me.account.organizations.at(-1).id)
  await page.goto(`/org/${id}`)
  const sections = page.getByRole('navigation', { name: 'Section menu' })
  await sections.getByRole('button').click()
  await expect(page.getByRole('menuitem')).toHaveCount(10)
  await page.getByRole('menuitem', { name: 'API keys' }).click()
  await expect(heading(page, 'API keys')).toBeVisible()
  await page.getByRole('button', { name: 'My account' }).click()
  await page.getByRole('menuitem', { name: 'الدارجة' }).click()
  await expect(page.locator('html')).toHaveAttribute('lang', 'ary')
  // Darija needs the spacing of Arabic: its letters join, and tight lines touch.
  const title = await page.locator('h1').evaluate((h) => {
    const s = getComputedStyle(h)
    return { spacing: s.letterSpacing, lines: parseFloat(s.lineHeight) / parseFloat(s.fontSize) }
  })
  expect(['normal', '0px']).toContain(title.spacing)
  expect(title.lines).toBeGreaterThanOrEqual(1.4)
})

test('text boxes grow with the text and have no handle', async ({ page }) => {
  await prepare(page, 'en')
  await page.goto('/')
  const box = page.locator('#check textarea')
  await expect(box).toHaveCSS('resize', 'none')
  const before = (await box.boundingBox())!.height
  await box.fill('One more line\n'.repeat(9))
  expect((await box.boundingBox())!.height).toBeGreaterThan(before)
})

test('the steps to add fiQ to a phone are explained', async ({ browser }) => {
  const { page } = await demo(browser, 'salma')
  await page.setViewportSize(PHONE)
  await page.goto('/check')
  await page.getByRole('button', { name: 'Add to my phone' }).click()
  await expect(page.getByText(/three dots/)).toBeVisible()
  await page.getByRole('radio', { name: 'iPhone' }).click()
  await expect(page.getByText(/Add to Home Screen/)).toBeVisible()
})

test('a picture of ordinary notes that mention a password is not called a scam', async ({ browser, page: canvas }) => {
  await canvas.setViewportSize({ width: 620, height: 400 })
  await canvas.setContent(`<body style="font:17px/1.6 sans-serif;padding:16px">${NOTES.replaceAll('\n', '<br>')}`)
  const picture = await canvas.screenshot()
  const { page } = await demo(browser, 'salma')
  await page.goto('/check')
  await page.locator('input[type=file][accept*=image]').setInputFiles({ name: 'notes.png', mimeType: 'image/png', buffer: picture })
  await page.getByRole('button', { name: 'Check', exact: true }).click()
  await page.waitForURL(/\/results\//)
  await expect(page.getByText(/mot de passe/).first()).toBeVisible({ timeout: 40_000 })
  await expect(page.getByText(/Probable scam|looks like a scam|known scam/)).toHaveCount(0)
})
