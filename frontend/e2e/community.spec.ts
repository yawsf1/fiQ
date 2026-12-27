import { Client, button, demo, expect, heading, mail, newPerson, someone, test, unique, words } from './support'

test('three strangers report, a moderator confirms, everyone is warned', async ({ browser }) => {
  const site = `${unique()}-cadeau.example`
  const people = await Promise.all([someone(browser, 'One'), someone(browser, 'Two'), someone(browser, 'Three')])
  // Random words sometimes resemble a scam fiQ knows, and it would rightly say so: this story needs one it has never met.
  let text = ''
  await expect(async () => {
    text = `${words(16)} confirmez votre carte bancaire sur https://${site}/ok`
    expect((await people[0].client.ok<{ campaign: unknown }>('POST', '/api/v1/public/quick-check', { content: text })).campaign).toBeNull()
  }).toPass()
  // One person repeating themselves is not a campaign.
  expect((await people[0].client.submit(text)).analysis.campaign).toBeNull()
  expect((await people[0].client.submit(text)).duplicate).toBe(true)
  expect((await people[1].client.submit(text)).analysis.campaign).toBeNull()
  await people[2].client.submit(text)

  const imane = await demo(browser, 'imane')
  let campaign: { id: string; name: string; reports: number; status: string } | undefined
  await expect
    .poll(
      async () => {
        const d = await imane.client.ok<{ items: { id: string; name: string; reports: number; status: string }[] }>(
          'GET',
          '/api/v1/admin/campaigns?status=CANDIDATE',
        )
        campaign = d.items.find((c) => c.name.includes(site.slice(0, 12)))
        return campaign?.status
      },
      { timeout: 25_000 },
    )
    .toBe('CANDIDATE')

  // Not confirmed yet: the radar says so.
  const reader = await someone(browser, 'Reader')
  await reader.page.goto(`/radar/${campaign!.id}`)
  await expect(reader.page.getByText('To confirm').first()).toBeVisible()

  await imane.page.goto(`/admin/campaigns/${campaign!.id}`)
  await button(imane.page, 'Confirm the scam').click()
  const dialog = imane.page.getByRole('dialog')
  await dialog.getByRole('button', { name: 'Confirm the scam' }).click()
  await expect(dialog.getByText('Fill in this field.')).toBeVisible() // a reason is mandatory
  await dialog.getByLabel('Reason').fill('Same link and wording from three regions')
  await dialog.getByRole('button', { name: 'Confirm the scam' }).click()
  await expect(imane.page.getByText('Confirmed').first()).toBeVisible()

  const after = await reader.client.submit(text)
  expect(after.analysis.risk).toBe('CONFIRMED_CAMPAIGN')
  expect(after.analysis.campaignVerified).toBe(true)
  await people[0].page.goto('/notifications')
  await expect(people[0].page.getByText(/The scam you reported is confirmed/)).toBeVisible({ timeout: 35_000 }) // the inbox refreshes every 30 s
})

test('a wrong report can be disputed and cleared', async ({ browser }) => {
  const site = `https://${unique()}-boutique.example/offre`
  const a = await someone(browser)
  await a.client.submit(`Votre compte bancaire sera suspendu, confirmez votre code sur ${site}`)
  const b = await someone(browser)
  let id = ''
  await expect
    .poll(
      async () => {
        const s = await b.client.submit(site, 'url')
        id = s.id
        return s.analysis.indicators.some((i) => i.reports > 0)
      },
      { timeout: 20_000, intervals: [1500] },
    )
    .toBe(true)
  await b.page.goto(`/results/${id}`)
  await b.page.getByRole('button', { name: 'It’s a mistake' }).first().click()
  const reason = `This is my own shop ${unique()}`
  await b.page.getByLabel('Your explanation').fill(reason)
  await button(b.page, 'Send to a moderator').click()
  await expect(b.page.getByText('Thank you, noted')).toBeVisible()

  const imane = await demo(browser, 'imane')
  await imane.page.goto('/admin/disputes')
  const item = imane.page.getByRole('listitem').filter({ hasText: reason })
  await item.getByRole('button', { name: 'Clear it' }).click()
  await imane.page.getByRole('dialog').getByLabel('Reason').fill('Owner explained')
  await imane.page.getByRole('dialog').getByRole('button', { name: 'Clear it' }).click()
  await expect(imane.page.getByText(reason)).toHaveCount(0)
  await b.page.goto('/notifications')
  await expect(b.page.getByText(/You were right about/)).toBeVisible({ timeout: 15_000 })
})

test('a family: invite, accept, choose what to share, receive the alert', async ({ browser }) => {
  const owner = await someone(browser, 'Nour Owner')
  await owner.page.goto('/family')
  await owner.page.getByLabel('Group name').fill('Dar Nour')
  await button(owner.page, 'Create the group').click()
  await expect(heading(owner.page, 'Dar Nour')).toBeVisible()
  const parent = await someone(browser, 'Hajja Parent')
  await button(owner.page, 'Invite a relative').click()
  await owner.page.getByRole('dialog').getByLabel('Email', { exact: true }).fill(parent.email)
  await button(owner.page, 'Send the invitation').click()
  await expect(owner.page.getByText('Invitation sent')).toBeVisible()

  const { path } = await mail(parent.client.http, parent.email, /invit|family/i)
  await parent.page.goto(path)
  await button(parent.page, 'Accept').click()
  await expect(heading(parent.page, 'Dar Nour')).toBeVisible()
  await expect(parent.page.getByRole('radio', { name: /^Nothing/ })).toBeChecked() // nothing is shared by default

  const risky = (n: string) => `${n} Maman, j'ai change de numero, envoie 2000 DH vite, c'est urgent`
  await parent.client.submit(risky(words(2)))
  await parent.page.getByRole('radio', { name: /^Only that I received/ }).click()
  await expect(parent.page.getByText('Saved').first()).toBeVisible()
  const secret = words(3)
  await parent.client.submit(risky(secret))
  await owner.page.goto('/family')
  await expect(owner.page.getByText(/Received something that looks like/)).toHaveCount(1, { timeout: 15_000 })
  await expect(owner.page.getByText(secret)).toHaveCount(0)

  await parent.page.getByRole('radio', { name: /^The risky message too/ }).click()
  await expect(parent.page.getByRole('radio', { name: /^The risky message too/ })).toBeChecked()
  await parent.page.waitForTimeout(500)
  const open = words(3)
  await parent.client.submit(risky(open))
  await expect(async () => {
    await owner.page.reload()
    await expect(owner.page.getByText(open)).toHaveCount(1, { timeout: 2_000 })
  }).toPass({ timeout: 20_000 })
})

test('first aid: follow steps, add proof, download the summary', async ({ page, context }) => {
  await newPerson(new Client(context.request))
  await page.goto('/first-aid')
  await page.getByRole('link', { name: /I sent money/ }).click()
  await expect(page.getByText(/Nobody can promise/)).toBeVisible()
  await button(page, 'Follow my progress').click()
  await expect(page).toHaveURL(/\/incidents\//)
  await page.getByRole('checkbox').first().click()
  await expect(page.getByRole('status').filter({ hasText: '1 of 7 steps done' })).toBeVisible()
  await page.getByLabel('Amount lost, in dirhams').fill('1500')
  await page.getByLabel('What happened, in your words').fill('Transfer sent on Monday')
  await button(page, 'Save').click()
  await expect(page.getByText('Saved').first()).toBeVisible()
  await button(page, 'Add proof').click()
  await page.getByRole('dialog').getByLabel('Details').fill('REF-8812 <script>alert(1)</script>')
  await button(page, 'Add').click()
  await expect(page.getByText(/REF-8812/)).toBeVisible()
  const [file] = await Promise.all([page.waitForEvent('download'), button(page, 'Download').click()])
  const html = await (await file.createReadStream()).toArray().then((c) => Buffer.concat(c).toString())
  expect(html).toContain('REF-8812')
  expect(html).not.toContain('<script>alert(1)')
  expect(html).toContain('1500')
})
