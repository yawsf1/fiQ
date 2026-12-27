/** Every drawing of scenes.tsx and the colour of the page it opens. */
export const TINTS = {
  bank: 'blue',
  network: 'blue',
  family: 'rose',
  check: 'sky',
  history: 'sand',
  radar: 'mint',
  aid: 'clay',
  mail: 'sky',
  settings: 'sky',
  coins: 'sand',
  alerts: 'clay',
  gate: 'mint',
  simulator: 'blue',
  vault: 'blue',
  book: 'sand',
  team: 'mint',
  board: 'sand',
  gift: 'rose',
  scales: 'sky',
  trace: 'rose',
  servers: 'mint',
  lock: 'mint',
  empty: 'sand',
  sms: 'clay',
  whatsapp: 'mint',
  call: 'sand',
  transfer: 'blue',
  link: 'rose',
} as const
export type World = keyof typeof TINTS

/** The drawing that tells each kind of scam, and each thing that can have happened. */
export const CATEGORY_WORLD: Record<string, World> = {
  BANK_IMPERSONATION: 'call',
  DELIVERY: 'sms',
  GOVERNMENT: 'mail',
  JOB_OFFER: 'board',
  INVESTMENT: 'coins',
  PRIZE: 'gift',
  CHARITY: 'transfer',
  RELATIVE: 'family',
  ACCOUNT_TAKEOVER: 'whatsapp',
}
export const SCENARIO_WORLD: Record<string, World> = {
  MONEY_SENT: 'transfer',
  BANK_DETAILS_SHARED: 'simulator',
  CODE_SHARED: 'whatsapp',
  LINK_OPENED: 'link',
  FILE_DOWNLOADED: 'sms',
  PERSONAL_DATA_SHARED: 'trace',
  CONTACTED_SUSPECT: 'call',
}
