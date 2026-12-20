import { afterEach, describe, expect, it, vi } from 'vitest'
import { constraints } from '@/contracts/constraints'
import { api, ApiError, query } from './api'
import { limit, text } from './forms'
import { setTheme } from './theme'

const replies = (...r: Response[]) => {
  const fetch = vi.fn<(url: string, init: RequestInit) => Promise<Response>>(async () => r.shift()!)
  vi.stubGlobal('fetch', fetch)
  return fetch
}
const refusal = (status: number, code: string) =>
  Response.json(
    { success: false, error: { code, messageKey: 'error.x', status, params: { limit: 3 }, fieldErrors: [], traceId: 't' } },
    { status },
  )

describe('api', () => {
  afterEach(() => void (document.cookie = 'XSRF-TOKEN=; max-age=0'))

  it('turns the backend envelope into one error type', async () => {
    replies(refusal(429, 'RATE_LIMITED'))
    const e = await api('GET', '/x').catch((x) => x)
    expect(e).toBeInstanceOf(ApiError)
    expect(e).toMatchObject({ code: 'RATE_LIMITED', status: 429, params: { limit: 3 }, traceId: 't' })
  })
  it('survives an answer that is not JSON', async () => {
    replies(new Response('<html>Bad gateway</html>', { status: 502 }))
    await expect(api('GET', '/x')).rejects.toMatchObject({ code: 'SERVICE_UNAVAILABLE', status: 502 })
  })
  it('renews a stale CSRF token once and repeats the request', async () => {
    document.cookie = 'XSRF-TOKEN=abc'
    const fetch = replies(refusal(403, 'CSRF_REJECTED'), Response.json({}), Response.json({ ok: 1 }))
    expect(await api('POST', '/x', { body: {} })).toEqual({ ok: 1 })
    expect(fetch).toHaveBeenCalledTimes(3)
    expect(fetch.mock.calls[0]![1].headers).toMatchObject({ 'X-XSRF-TOKEN': 'abc' })
  })
  it('announces an ended session', async () => {
    const heard = vi.fn()
    window.addEventListener('fiq:signed-out', heard, { once: true })
    replies(refusal(401, 'UNAUTHENTICATED'))
    await api('GET', '/x').catch(() => undefined)
    expect(heard).toHaveBeenCalled()
  })
  it('leaves empty filters out of the address', () => {
    expect(query({ a: '', b: null, c: undefined, d: 0, e: 'é&' })).toBe('?d=0&e=%C3%A9%26')
  })
})

describe('form rules come from the backend contract', () => {
  const message = (value: string, contract: 'RegisterRequest', field: 'email' | 'password' | 'name') => {
    const r = text(contract, field).safeParse(value)
    return r.success ? null : JSON.parse(r.error.issues[0]!.message).key
  }
  it('required, format and length', () => {
    expect(message('  ', 'RegisterRequest', 'email')).toBe('validation.required')
    expect(message('nope', 'RegisterRequest', 'email')).toBe('validation.email')
    expect(message('a@b.test', 'RegisterRequest', 'email')).toBeNull()
    const { minLength } = constraints.RegisterRequest.password
    expect(message('x'.repeat(minLength - 1), 'RegisterRequest', 'password')).toBe('validation.length')
    expect(message('x'.repeat(minLength), 'RegisterRequest', 'password')).toBeNull()
    expect(message('x'.repeat(limit('RegisterRequest', 'name') + 1), 'RegisterRequest', 'name')).toMatch(/ength$/)
  })
})

it('remembers a theme, and forgets it for "system"', () => {
  setTheme('dark')
  expect(document.documentElement.dataset.theme).toBe('dark')
  expect(localStorage.getItem('fiq-theme')).toBe('dark')
  setTheme('system')
  expect(localStorage.getItem('fiq-theme')).toBeNull()
  expect(document.documentElement.dataset.theme).toBe('light')
})
