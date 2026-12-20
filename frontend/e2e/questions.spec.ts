import type { Page } from '@playwright/test'
import { button, Client, expect, test } from './support'

const CODE = 'khoya sifti liya lcode li jak daba daroori'

async function quick(page: Page, message: string, submit: string) {
  await page.goto('/')
  await page.locator('#check textarea').fill(message)
  await button(page, submit).click()
}

/** Every suggested question must find fiQ's own answer, or pressing it could cost an AI call. */
for (const [lang, submit, chips] of [
  ['en', 'Is it a scam?', 4],
  ['fr', 'C’est une arnaque ?', 4],
  ['ar', 'هل هي رسالة احتيال؟', 4],
  ['ary', 'واش هادا نصب؟', 4],
] as const) {
  test.describe(lang, () => {
    test.use({ lang })
    test('the suggested questions are answered without a model', async ({ page }) => {
      const answers: { topic: string; ai: boolean }[] = []
      page.on('response', async (r) => {
        if (r.url().endsWith('/public/questions')) answers.push(await r.json())
      })
      await quick(page, CODE, submit)
      const section = page.locator('#check section', { has: page.locator('input') })
      const chip = section.locator('form').locator('xpath=preceding-sibling::div').getByRole('button')
      await expect(chip).toHaveCount(chips, { timeout: 20_000 })
      for (let left = chips; left > 0; left--) {
        await chip.first().click()
        await expect(chip).toHaveCount(left - 1)
      }
      await expect.poll(() => answers.length).toBe(chips)
      expect(answers.map((a) => a.topic).sort()).toEqual(['ARE_YOU_SURE', 'GAVE_CODE', 'KNOWS_ME', 'TELL_FAMILY'])
      expect(answers.every((a) => !a.ai)).toBe(true)
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    })
  })
}

test('a typed doubt gets an answer and the right first-aid page', async ({ page, context }) => {
  const me = new Client(context.request)
  await me.ok('POST', '/api/v1/auth/guest', { language: 'en' })
  const s = await me.submit(CODE)
  await page.goto(`/results/${s.id}`)
  const box = page.getByLabel('Ask your question')
  await button(page, 'Ask').click()
  await expect(page.locator('form [role=alert]')).toBeVisible()
  await box.fill('zut, je lui ai déjà envoyé le code')
  await button(page, 'Ask').click()
  await expect(page.getByText('Act now: a code can open your account')).toBeVisible()
  await expect(box).toHaveValue('')
  // Without a model fiQ admits it rather than guess.
  await box.fill('is the green padlock on their page a good sign')
  await button(page, 'Ask').click()
  await expect(page.getByText('fiQ has no sure answer to that.')).toBeVisible()
  await page.getByRole('link', { name: 'What to do, step by step' }).click()
  await expect(page).toHaveURL(new RegExp(`/first-aid/CODE_SHARED\\?from=${s.id}`))
})
