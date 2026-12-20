import { randomInt, randomUUID } from 'node:crypto'
import { existsSync, readFileSync } from 'node:fs'
import { expect, test as base, type APIRequestContext, type APIResponse, type Browser, type Page } from '@playwright/test'

const MAILPIT = process.env.MAILPIT_URL ?? 'http://localhost:8025'
export const PASSWORD = 'olive mint samovar 42'

/** The demo password lives in .env, never in the repository. */
export const demoPassword = () => {
  if (process.env.FIQ_DEMO_PASSWORD) return process.env.FIQ_DEMO_PASSWORD
  const file = new URL('../../.env', import.meta.url)
  const value = existsSync(file) && readFileSync(file, 'utf8').match(/^FIQ_DEMO_PASSWORD=(.+)$/m)?.[1]
  if (!value) throw new Error('FIQ_DEMO_PASSWORD is not set')
  return value
}

/** Every test fails on an uncaught page error, whatever else it asserts. */
export const test = base.extend<{ lang: string }>({
  lang: ['en', { option: true }],
  page: async ({ page, lang }, use) => {
    const errors: string[] = []
    page.on('pageerror', (e) => errors.push(e.message))
    await prepare(page, lang)
    await use(page)
    expect(errors).toEqual([])
  },
})
export { expect }

export const prepare = (page: Page, lang = 'en') =>
  page.addInitScript((l) => void (localStorage.getItem('fiq-lang') ?? localStorage.setItem('fiq-lang', l)), lang)

/** The same cookie + CSRF exchange the web app does. */
export class Client {
  constructor(readonly http: APIRequestContext) {}
  async call(method: string, path: string, data?: unknown, headers: Record<string, string> = {}): Promise<APIResponse> {
    let state = await this.http.storageState()
    if (!state.cookies.some((c) => c.name === 'XSRF-TOKEN')) {
      await this.http.get('/api/v1/auth/session')
      state = await this.http.storageState()
    }
    const token = state.cookies.find((c) => c.name === 'XSRF-TOKEN')?.value ?? ''
    return this.http.fetch(path, {
      method,
      data,
      headers: { 'X-XSRF-TOKEN': decodeURIComponent(token), 'Accept-Language': 'en', ...headers },
    })
  }
  async ok<T = Record<string, never>>(method: string, path: string, data?: unknown, headers?: Record<string, string>): Promise<T> {
    const r = await this.call(method, path, data, headers)
    expect(r.ok(), `${method} ${path} -> ${r.status()} ${r.ok() ? '' : await r.text()}`).toBe(true)
    const body = await r.text()
    return (body ? JSON.parse(body) : undefined) as T
  }
  login = (email: string, password: string) => this.ok('POST', '/api/v1/auth/login', { email, password })
  async submit(content: string, kind = 'text') {
    const s = await this.ok<Submission>('POST', `/api/v1/submissions/${kind}`, { content }, { 'Idempotency-Key': randomUUID() })
    return this.settled(s.id)
  }
  async settled(id: string) {
    let s!: Submission
    await expect
      .poll(async () => (s = await this.ok<Submission>('GET', `/api/v1/submissions/${id}`)).status, { timeout: 25_000 })
      .not.toMatch(/RECEIVED|ANALYZING/)
    return s
  }
}
export interface Submission {
  id: string
  status: string
  duplicate: boolean
  content: string
  analysis: {
    risk: string
    category: string
    signals: { code: string }[]
    campaign: { id: string; name: string; reports: number } | null
    campaignVerified: boolean
    indicators: { id: string; display: string; reports: number }[]
  }
}

export async function mail(request: APIRequestContext, to: string, subject: RegExp) {
  let text = ''
  let html = ''
  await expect
    .poll(
      async () => {
        const found = await (await request.get(`${MAILPIT}/api/v1/search`, { params: { query: `to:${to}` } })).json()
        const hit = found.messages.find((m: { Subject: string }) => subject.test(m.Subject))
        if (hit) ({ Text: text, HTML: html } = await (await request.get(`${MAILPIT}/api/v1/message/${hit.ID}`)).json())
        return !!hit
      },
      { message: `an email to ${to} matching ${subject}`, timeout: 20_000 },
    )
    .toBe(true)
  const link = text.match(/https?:\/\/\S+/)?.[0]
  expect(link, text).toBeTruthy()
  const url = new URL(link!)
  return { text, html, path: url.pathname + url.search }
}

export const unique = () => randomUUID().slice(0, 8)
/** Words no other test or seeded report contains, so each run starts from an unknown message. */
export const words = (n: number) =>
  Array.from({ length: n }, () =>
    Array.from({ length: 7 }, (_, i) => (i % 2 ? 'aeiou'[randomInt(5)] : 'bdfgklmnprstvz'[randomInt(14)])).join(''),
  ).join(' ')

/** A verified account created through the public API and a real email. */
export async function newPerson(client: Client, name = 'Test Person') {
  const email = `e2e-${unique()}@example.test`
  await client.ok('POST', '/api/v1/public/identity/register', { name, email, password: PASSWORD, language: 'en' })
  const { path } = await mail(client.http, email, /confirm|verify/i)
  await client.ok('POST', '/api/v1/public/identity/verify-email', { token: new URL(path, 'http://x').searchParams.get('token') })
  await client.login(email, PASSWORD)
  return { email, name }
}
/** A signed-in browser page for someone new. */
export async function someone(browser: Browser, name?: string, lang = 'en') {
  const context = await browser.newContext()
  const page = await context.newPage()
  await prepare(page, lang)
  const client = new Client(context.request)
  const person = await newPerson(client, name)
  return { ...person, page, client, context }
}
export async function demo(browser: Browser, who: string) {
  const context = await browser.newContext()
  const page = await context.newPage()
  await prepare(page)
  const client = new Client(context.request)
  await client.login(`${who}@demo.fiq.test`, demoPassword())
  return { page, client, context }
}
export const heading = (page: Page, name: string | RegExp) => page.getByRole('heading', { name })
export const button = (page: Page, name: string | RegExp) => page.getByRole('button', { name, exact: typeof name === 'string' })
