import type { components as Account } from '@/contracts/account'
import type { components as Identity } from '@/contracts/identity'
import type { components as Intelligence } from '@/contracts/intelligence'
import type { components as Protection } from '@/contracts/protection'
import type { components as Submission } from '@/contracts/submission'
import type { components as Trust } from '@/contracts/trust'

/** OpenAPI marks response fields optional; the services always send them (sometimes as null, guarded where it matters). */
export type Full<T> = T extends (infer U)[] ? Full<U>[] : T extends object ? { [K in keyof T]-?: Full<NonNullable<T[K]>> } : T
type A = Account['schemas']
type I = Intelligence['schemas']
type P = Protection['schemas']
type S = Submission['schemas']
type T = Trust['schemas']
export type Overview = Full<A['Overview']>
export type Org = Full<A['OrgView']>
export type Family = Full<A['FamilyView']>
export type Plan = Full<A['Plan']>
export type Billing = Full<A['Billing']>
export type Payment = Full<A['PaymentView']>
export type Invitation = Full<A['Invitation']>
export type Member = Full<A['Member']>
export type AuditView = Full<A['AuditView']>
export type AdminOrg = Full<A['AdminOrg']>
export type AdminUser = Full<Identity['schemas']['AdminUser']>
export type SecurityEvent = Full<Identity['schemas']['SecurityEventView']>
export type Analysis = Full<S['Analysis']>
export type QuestionAnswer = Omit<Full<S['QuestionAnswer']>, 'text' | 'scenario'> & { text: string | null; scenario: string | null }
export type Submitted = Full<S['SubmissionView']>
export type SubmissionSummary = Full<S['SubmissionSummary']>
export type AdminSubmission = Full<S['AdminSubmission']>
export type CheckUsage = Omit<Full<S['CheckUsage']>, 'nextAt'> & { nextAt: string | null }
export type AiHealth = Full<S['AiHealth']>
export type AiSaving = AiHealth['savings'][number]
export type Radar = Full<I['Radar']>
export type CampaignSummary = Full<I['CampaignSummary']>
export type CampaignDetail = Full<I['CampaignDetail']>
export type IndicatorResult = Full<I['IndicatorResult']>
export type ReportItem = Full<I['ReportItem']>
export type DisputeItem = Full<I['DisputeItem']>
export type HistoryItem = Full<I['HistoryItem']>
export type Queue = Full<I['Queue']>
export type Incident = Full<P['IncidentView']>
export type IncidentSummary = Full<P['IncidentSummary']>
export type AidPlan = Full<P['PlanPreview']>
export type Inbox = Full<P['Inbox']>
export type Notice = Full<P['NotificationView']>
export type ApiKey = Full<T['KeyView']>
export type NewKey = Full<T['NewKey']>
export type Usage = Full<T['Usage']>
export type CheckItem = Full<T['CheckItem']>
export type Network = Full<T['Network']>
export type PaymentAlert = Full<T['AlertView']>
export type Transfer = Full<T['TransactionResponse']>
export type Page<X> = { items: X[]; total: number; page: number; size: number }
export type Risk = Analysis['risk']
export type User = { id: string; email: string; name: string; roles: string[] }
export type Me = { user: User; account: Overview | null; unread: number | null }
export type Bootstrap = { me: Me | null; oidc: 'GOOGLE' | 'OTHER' | null; demo: boolean; guests: boolean; link: string | null }
export type DeviceSession = { id: string; agent: string | null; startedAt: string; lastSeenAt: string; current: boolean }

export interface FieldError {
  field: string
  code: string
  messageKey: string
  params: Record<string, unknown>
}

/** The backend envelope as an exception. NETWORK is the only code invented on this side. */
export class ApiError extends Error {
  constructor(
    readonly code: string,
    readonly messageKey: string,
    readonly status: number,
    readonly params: Record<string, unknown> = {},
    readonly fieldErrors: FieldError[] = [],
    readonly traceId?: string,
  ) {
    super(code)
  }
}

const csrf = () => document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]+)/)?.[1]
let language = 'fr'
export const setApiLanguage = (l: string) => void (language = l)

interface Options {
  body?: unknown
  form?: FormData
  headers?: Record<string, string>
  signal?: AbortSignal
  text?: boolean
}

async function send(method: string, path: string, o: Options): Promise<Response> {
  const headers: Record<string, string> = { 'Accept-Language': language, ...o.headers }
  const token = csrf()
  if (method !== 'GET' && token) headers['X-XSRF-TOKEN'] = decodeURIComponent(token)
  if (o.body !== undefined) headers['Content-Type'] = 'application/json'
  try {
    return await fetch(path, {
      method,
      headers,
      body: o.form ?? (o.body === undefined ? undefined : JSON.stringify(o.body)),
      signal: o.signal,
      credentials: 'same-origin',
    })
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new ApiError('NETWORK', 'error.network', 0)
  }
}

async function toError(r: Response): Promise<ApiError> {
  try {
    const { error } = await r.json()
    return new ApiError(error.code, error.messageKey, error.status, error.params ?? {}, error.fieldErrors ?? [], error.traceId)
  } catch {
    return r.status === 413
      ? new ApiError('PAYLOAD_TOO_LARGE', 'error.payloadTooLarge', 413)
      : new ApiError('SERVICE_UNAVAILABLE', 'error.serviceUnavailable', r.status)
  }
}

export async function api<T>(method: 'GET' | 'POST' | 'PUT' | 'DELETE', path: string, options: Options = {}): Promise<T> {
  let r = await send(method, path, options)
  if (!r.ok) {
    let error = await toError(r)
    if (error.code === 'CSRF_REJECTED') {
      await send('GET', '/api/v1/auth/session', {}) // issues a fresh token; the request never ran, so repeating it is safe
      r = await send(method, path, options)
      if (!r.ok) error = await toError(r)
    }
    if (!r.ok) {
      if (error.code === 'UNAUTHENTICATED') window.dispatchEvent(new Event('fiq:signed-out'))
      throw error
    }
  }
  if (options.text) return (await r.text()) as T
  const body = await r.text()
  return (body ? JSON.parse(body) : undefined) as T
}
export const get = <T>(path: string, signal?: AbortSignal) => api<T>('GET', path, { signal })
export const query = (params: Record<string, string | number | boolean | null | undefined>) => {
  const q = new URLSearchParams()
  for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== null && v !== '') q.set(k, String(v))
  const s = q.toString()
  return s ? `?${s}` : ''
}
