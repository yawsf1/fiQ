import type { Org } from './api'

type Role = Org['role']
const EVERYONE: Role[] = ['OWNER', 'ADMIN', 'ANALYST', 'DEVELOPER', 'VIEWER']
const MANAGERS: Role[] = ['OWNER', 'ADMIN']

/**
 * Who may open which part of an organisation. The menu and the routes both read this table, so a page that is not offered
 * cannot be reached by typing its address either. The services enforce the same roles on every call.
 */
export const ORG_ACCESS = {
  overview: EVERYONE,
  alerts: EVERYONE,
  checks: EVERYONE,
  docs: EVERYONE,
  team: EVERYONE,
  live: ['OWNER', 'ADMIN', 'ANALYST'],
  simulator: ['OWNER', 'ADMIN', 'ANALYST'],
  keys: ['OWNER', 'ADMIN', 'DEVELOPER'],
  billing: MANAGERS,
  settings: MANAGERS,
} satisfies Record<string, Role[]>
export type OrgSection = keyof typeof ORG_ACCESS

/** The four banks of the live demonstration: the page needs someone who may act for all of them. */
export const liveBanks = (orgs: Org[]) =>
  orgs.filter((o) => o.sector === 'BANK' && o.plan !== 'SANDBOX' && (ORG_ACCESS.live as Role[]).includes(o.role)).slice(0, 4)

export function mayOpen(section: OrgSection, org: Org, all: Org[]) {
  if (!(ORG_ACCESS[section] as Role[]).includes(org.role)) return false
  if (section !== 'live') return true
  const banks = liveBanks(all)
  return banks.length === 4 && banks.some((b) => b.id === org.id)
}
export const isStaff = (roles: string[]) => roles.some((r) => r === 'MODERATOR' || r === 'ADMIN')

/** Only addresses inside this site, so a link cannot send somebody elsewhere after signing in. */
export const safePath = (p: unknown) => (typeof p === 'string' && /^\/(?![/\\])/.test(p) ? p : null)

/** Where the app opens: on the bank for somebody who works at one, on the desk for a moderator, on a check for everybody else. */
export function homeOf(me: { user: { roles: string[] }; account?: { organizations: { id: string }[] } | null }) {
  const org = me.account?.organizations[0]
  return org ? `/org/${org.id}` : isStaff(me.user.roles) ? '/admin' : '/check'
}
