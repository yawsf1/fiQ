import { screen, waitFor, within } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { darijaAgo } from '@/lib/format'
import { setLanguage } from '@/lib/i18n'
import { backend, bootstrap, failure, visit } from '@/test-utils'

const SESSION = 'GET /api/v1/auth/session'
const QUICK = 'POST /api/v1/public/quick-check'
/** The first page of a run is loaded then, which takes longer than a second on a busy machine. */
const SLOW = { timeout: 5000 }
const SCAM = {
  risk: 'HIGH',
  score: 0.9,
  category: 'DELIVERY',
  signals: [{ code: 'KNOWN_SCAM', weight: 0.5, params: { family: 'parcel-fee' } }],
  actions: ['DO_NOT_PAY'],
  sources: {},
  explanation: null,
}
beforeEach(() => setLanguage('en'))

describe('people who only want to try', () => {
  it('are let in with one press, in their language', async () => {
    let inside = false
    const calls = backend({
      [SESSION]: () => ({ ...bootstrap(inside ? ['USER'] : null), guests: true }),
      'POST /api/v1/auth/guest': () => {
        inside = true
        return bootstrap(['USER']).me
      },
    })
    const { user, router } = visit('/login')
    await user.click(await screen.findByRole('button', { name: 'Try without an account' }, SLOW))
    await waitFor(() => expect(router.state.location.pathname).toBe('/check'))
    expect(calls.find((c) => c.key.endsWith('/guest'))!.init.body).toBe('{"language":"en"}')
  })
  it('can scan the address in both themes: the code brings its own white paper', async () => {
    backend({ [SESSION]: { ...bootstrap(null), link: 'https://fiq.example.com' } })
    const { user } = visit('/')
    await user.click(await screen.findByRole('button', { name: 'Open on your phone' }, SLOW))
    const code = await screen.findByRole('img', { name: /fiq\.example\.com/ })
    const [paper, ink] = [code.querySelector('rect')!, code.querySelector('path')!]
    expect([paper.getAttribute('fill'), ink.getAttribute('fill')]).toEqual(['#fff', '#000'])
    expect(`0 0 ${paper.getAttribute('width')} ${paper.getAttribute('height')}`).toBe(code.getAttribute('viewBox'))
  })
  it('read why when there are too many of them', async () => {
    backend({
      [SESSION]: { ...bootstrap(null), guests: true },
      'POST /api/v1/auth/guest': failure(429, 'RATE_LIMITED', 'error.rateLimited', { params: { retryAfter: 60 } }),
    })
    const { user } = visit('/register')
    await user.click(await screen.findByRole('button', { name: 'Try without an account' }, SLOW))
    expect(await screen.findByRole('alert')).toHaveTextContent(/60 seconds/)
  })
  it('are not offered it when the server does not want guests', async () => {
    backend({ [SESSION]: bootstrap(null) })
    visit('/login')
    await screen.findByRole('heading', { name: 'Sign in' })
    expect(screen.queryByRole('button', { name: 'Try without an account' })).toBeNull()
  })
  it('find a code to scan only while there is a public address', async () => {
    backend({ [SESSION]: { ...bootstrap(null), link: 'https://jury.ngrok-free.app' } })
    const { user } = visit('/')
    await user.click(await screen.findByRole('button', { name: 'Open on your phone' }, SLOW))
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByRole('img', { name: 'Code that opens jury.ngrok-free.app' })).toBeInTheDocument()
    expect(dialog).toHaveTextContent('Visit Site')
  })
})

describe('sharing with fiQ', () => {
  const box = (text?: string) =>
    vi.stubGlobal('caches', {
      open: async () => ({ match: async (k: string) => (k === '/share/text' && text ? new Response(text) : undefined) }),
      delete: async () => true,
    })
  it('checks what arrived without another press, and offers a warning that does not repeat it', async () => {
    box('Votre colis est bloque, payez 20 DH')
    const calls = backend({ [SESSION]: bootstrap(null), [QUICK]: SCAM })
    const { user } = visit('/share')
    await user.click(await screen.findByRole('button', { name: 'Warn others' }, SLOW))
    expect(calls.filter((c) => c.key === QUICK)).toHaveLength(1)
    expect(calls.find((c) => c.key === QUICK)!.init.body).toContain('Votre colis est bloque')
    const dialog = await screen.findByRole('dialog')
    expect(dialog).toHaveTextContent('fee for a blocked parcel')
    const link = within(dialog).getByRole('link', { name: 'WhatsApp' }).getAttribute('href')!
    expect(link).toMatch(/^https:\/\/wa\.me\/\?text=/)
    expect(decodeURIComponent(link)).not.toContain('Votre colis')
  })
  it('says so when nothing arrived', async () => {
    box()
    backend({ [SESSION]: bootstrap(null) })
    visit('/share')
    expect(await screen.findByRole('heading', { name: 'Nothing arrived' })).toBeInTheDocument()
  })
})

it('every published figure about Morocco leads to its source', async () => {
  backend({ [SESSION]: bootstrap(null) })
  visit('/')
  const section = (await screen.findByRole('heading', { name: 'This is happening in Morocco, now' }, SLOW)).closest('section')!
  const sources = within(section).getAllByRole('link')
  expect(sources).toHaveLength(8)
  for (const a of sources) expect(a.getAttribute('href')).toMatch(/^https:\/\//)
  expect(section).toHaveTextContent('Half of the scams are over in less than 30 minutes')
})

it('tells time in Darija', () => {
  expect([0, -1, -2, -5, -20].map((n) => darijaAgo(n, 'minute'))).toEqual([
    'دابا',
    'هادي دقيقة',
    'هادي جوج دقايق',
    'هادي 5 دقايق',
    'هادي 20 دقيقة',
  ])
  expect(darijaAgo(3, 'hour')).toBe('من هنا ل 3 سوايع')
})
