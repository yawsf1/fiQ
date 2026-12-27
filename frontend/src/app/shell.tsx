import { useQuery } from '@tanstack/react-query'
import {
  Bell,
  BookOpen,
  Building2,
  Check,
  ChevronDown,
  ChevronsUpDown,
  Fingerprint,
  Globe,
  History,
  KeyRound,
  Landmark,
  LayoutDashboard,
  LifeBuoy,
  ListChecks,
  LogOut,
  Megaphone,
  Menu as MenuIcon,
  MessageSquareWarning,
  Moon,
  Network,
  Plus,
  Radar,
  ReceiptText,
  Scale,
  ScanSearch,
  ScrollText,
  Search,
  ServerCog,
  Settings,
  ShieldCheck,
  Siren,
  Smartphone,
  Sun,
  Tag,
  User,
  Users,
  Workflow,
  X,
  type LucideIcon,
} from 'lucide-react'
import { Dialog as RxDialog, Popover } from 'radix-ui'
import { Suspense, useEffect, useRef, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, NavLink, Outlet, useLocation, useNavigate, useParams } from 'react-router'
import { useQueryClient } from '@tanstack/react-query'
import { cx } from '@/design/cx'
import { Logo, RoosterMark } from '@/design/Logo'
import { ButtonLink, IconButton, Menu, MenuItem, MenuLabel, MenuLine, PageLoading } from '@/design/ui'
import { homeOf, isStaff, mayOpen, type OrgSection } from '@/lib/access'
import { useAct } from '@/lib/act'
import { api, get, type Inbox, type Me, type Org } from '@/lib/api'
import { LANGUAGES, setLanguage } from '@/lib/i18n'
import { SESSION, useBootstrap, useMe } from '@/lib/session'
import { setTheme, useTheme } from '@/lib/theme'
import { AddToPhone } from './AddToPhone'
import { ChecksUsed } from './ChecksUsed'
import { Palette } from './Palette'

/** Focus and scroll follow navigation, so keyboard and screen-reader users land on the new page. */
export function useRouteFocus() {
  const { pathname, hash, key } = useLocation()
  useEffect(() => {
    if (hash) return
    window.scrollTo(0, 0)
    document.querySelector<HTMLElement>('main h1')?.focus({ preventScroll: true })
  }, [pathname, hash])
  // `key` changes on every click, so the same link works a second time.
  useEffect(() => {
    if (!hash) return
    const timer = setTimeout(() => document.getElementById(hash.slice(1))?.scrollIntoView({ block: 'center' }), 60)
    return () => clearTimeout(timer)
  }, [hash, key])
}

/** Two neighbours, two jobs: one button for the language, one for light or dark. */
export function Preferences() {
  const { t, i18n } = useTranslation()
  const { resolved } = useTheme()
  const dark = resolved === 'dark'
  return (
    <div className="flex items-center">
      <Menu
        trigger={
          <button
            type="button"
            className="inline-flex min-h-10 items-center gap-1.5 rounded-md px-2.5 text-[0.9rem] font-medium text-ink-2 transition-colors hover:bg-muted-soft hover:text-ink"
            aria-label={t('nav.language')}
          >
            <Globe className="size-4.5" aria-hidden />
            <span>{LANGUAGES.find((l) => l.code === i18n.language)?.short}</span>
            <ChevronDown className="size-3.5" aria-hidden />
          </button>
        }
      >
        {LANGUAGES.map((l) => (
          <MenuItem key={l.code} onSelect={() => void setLanguage(l.code)} lang={l.code} className="justify-between">
            {l.label}
            {i18n.language === l.code && <Check className="size-4 text-accent" aria-hidden />}
          </MenuItem>
        ))}
      </Menu>
      <IconButton label={t(dark ? 'nav.toLight' : 'nav.toDark')} onClick={() => setTheme(dark ? 'light' : 'dark')}>
        {dark ? <Sun className="size-4.5" /> : <Moon className="size-4.5" />}
      </IconButton>
    </div>
  )
}

const Skip = () => {
  const { t } = useTranslation()
  return (
    <a
      href="#main"
      className="sr-only focus:not-sr-only focus:fixed focus:start-4 focus:top-4 focus:z-(--z-toast) focus:rounded-md focus:bg-ink focus:px-4 focus:py-2 focus:text-bg"
    >
      {t('nav.skip')}
    </a>
  )
}
const Page = ({ children }: { children?: ReactNode }) => <Suspense fallback={<PageLoading />}>{children ?? <Outlet />}</Suspense>

// ---- public -----------------------------------------------------------------------------------------------------------

const PRODUCT = [
  { to: '/how-it-works', label: 'nav.how', detail: 'nav.howDetail', icon: Workflow },
  { to: '/radar', label: 'nav.radar', detail: 'nav.radarDetail', icon: Radar },
  { to: '/#check', label: 'nav.check', detail: 'nav.checkDetail', icon: ScanSearch },
  { to: '/first-aid', label: 'nav.aid', detail: 'nav.aidDetail', icon: LifeBuoy },
] as const
const PUBLIC = [
  ['/business', 'nav.business'],
  ['/pricing', 'nav.pricing'],
] as const
const navLink = (active: boolean) =>
  cx(
    'relative flex h-full items-center gap-1.5 px-3.5 text-[0.94rem] font-medium transition-colors hover:text-ink',
    'after:absolute after:inset-x-3.5 after:-bottom-px after:h-0.5 after:bg-accent after:transition-opacity',
    active ? 'text-ink after:opacity-100' : 'text-ink-2 after:opacity-0',
  )

/** Product opens on click, not on hover, so it works the same with a finger, a mouse and a keyboard. */
function ProductMenu() {
  const { t } = useTranslation()
  const { pathname } = useLocation()
  const [open, setOpen] = useState(false)
  useEffect(() => setOpen(false), [pathname])
  const active = PRODUCT.some((p) => pathname.startsWith(p.to))
  return (
    <Popover.Root open={open} onOpenChange={setOpen}>
      <Popover.Trigger className={navLink(active || open)}>
        {t('nav.product')}
        <ChevronDown className={cx('size-4 transition-transform', open && 'rotate-180')} aria-hidden />
      </Popover.Trigger>
      <Popover.Portal>
        <Popover.Content
          align="start"
          sideOffset={9}
          collisionPadding={16}
          aria-label={t('nav.product')}
          className="z-(--z-toast) w-[min(38rem,calc(100vw-2rem))] rounded-lg border border-line bg-surface p-2 shadow-3 animate-[pop_.14s_var(--ease-out)]"
        >
          <ul className="grid sm:grid-cols-2">
            {PRODUCT.map((p) => (
              <li key={p.to}>
                <Link
                  to={p.to}
                  onClick={() => setOpen(false)}
                  className="flex h-full gap-3.5 rounded-md p-3.5 transition-colors hover:bg-sunken"
                >
                  <span className="grid size-9 shrink-0 place-items-center rounded-md bg-accent-soft text-accent">
                    <p.icon className="size-5" aria-hidden />
                  </span>
                  <span>
                    <span className="block font-semibold leading-snug">{t(p.label)}</span>
                    <span className="mt-0.5 block text-[0.86rem] leading-snug text-ink-2">{t(p.detail)}</span>
                  </span>
                </Link>
              </li>
            ))}
          </ul>
        </Popover.Content>
      </Popover.Portal>
    </Popover.Root>
  )
}

/** The logo leads to the front page, wherever it is. */
function Home({ className, mark, onClick }: { className?: string; mark?: boolean; onClick?: () => void }) {
  const { t } = useTranslation()
  return (
    <Link
      to="/"
      onClick={onClick}
      aria-label={`fiQ, ${t('nav.home')}`}
      className={cx('flex min-h-11 w-fit shrink-0 items-center', className)}
    >
      {mark ? <RoosterMark className="size-8.5" /> : <Logo />}
    </Link>
  )
}

function MobileMenu() {
  const { t } = useTranslation()
  const me = useMe()
  const [open, setOpen] = useState(false)
  const { pathname, hash } = useLocation()
  useEffect(() => setOpen(false), [pathname, hash])
  return (
    <RxDialog.Root open={open} onOpenChange={setOpen}>
      <RxDialog.Trigger
        className="grid size-10 place-items-center rounded-md border border-line hover:bg-muted-soft lg:hidden"
        aria-label={t('nav.menu')}
      >
        <MenuIcon className="size-5" />
      </RxDialog.Trigger>
      <RxDialog.Portal>
        <RxDialog.Content
          aria-describedby={undefined}
          className="fixed inset-0 z-(--z-overlay) flex flex-col overflow-y-auto bg-bg animate-[pop_.16s]"
        >
          <RxDialog.Title className="sr-only">{t('nav.menu')}</RxDialog.Title>
          <div className="flex h-16 shrink-0 items-center justify-between border-b border-line px-5">
            <Home onClick={() => setOpen(false)} />
            <RxDialog.Close className="grid size-10 place-items-center rounded-md border border-line" aria-label={t('common.close')}>
              <X className="size-5" />
            </RxDialog.Close>
          </div>
          <nav className="divide-y divide-line px-5" aria-label={t('nav.main')}>
            {PUBLIC.map(([to, k]) => (
              <Link key={to} to={to} className="flex min-h-14 items-center gap-3.5 font-medium">
                {to === '/business' ? (
                  <Landmark className="size-5 text-accent" aria-hidden />
                ) : (
                  <Tag className="size-5 text-accent" aria-hidden />
                )}
                {t(k)}
              </Link>
            ))}
            {PRODUCT.map((p) => (
              <Link key={p.to} to={p.to} onClick={() => setOpen(false)} className="flex min-h-14 items-center gap-3.5 font-medium">
                <p.icon className="size-5 text-accent" aria-hidden />
                {t(p.label)}
              </Link>
            ))}
          </nav>
          <div className="mt-auto grid gap-2.5 p-5">
            <div className="-ms-2.5 mb-1 sm:hidden">
              <Preferences />
            </div>
            {me ? (
              <ButtonLink to={homeOf(me)} size="lg" variant="primary">
                {t('nav.open')}
              </ButtonLink>
            ) : (
              <>
                <ButtonLink to="/register" size="lg" variant="primary">
                  {t('nav.register')}
                </ButtonLink>
                <ButtonLink to="/login" size="lg">
                  {t('nav.login')}
                </ButtonLink>
              </>
            )}
            <AddToPhone variant="quiet" size="lg" />
          </div>
        </RxDialog.Content>
      </RxDialog.Portal>
    </RxDialog.Root>
  )
}

export function PublicLayout({ bare }: { bare?: boolean }) {
  useRouteFocus()
  const { t } = useTranslation()
  const me = useMe()
  return (
    <div className="flex min-h-dvh flex-col">
      <Skip />
      <header className="sticky top-0 z-(--z-header) border-b border-line bg-bg/94 backdrop-blur-sm">
        <div className="frame frame-pad flex h-16 items-center gap-2">
          <Home className="lg:me-5" />
          <nav aria-label={t('nav.main')} className="flex h-full max-lg:hidden">
            <NavLink to="/business" className={({ isActive }) => navLink(isActive)}>
              {t('nav.business')}
            </NavLink>
            <ProductMenu />
            <NavLink to="/pricing" className={({ isActive }) => navLink(isActive)}>
              {t('nav.pricing')}
            </NavLink>
          </nav>
          <div className="ms-auto flex items-center gap-2">
            <span className={cx(me && 'max-sm:hidden')}>
              <Preferences />
            </span>
            <span className="h-5 w-px bg-line max-sm:hidden" aria-hidden />
            {me ? (
              <ButtonLink to={homeOf(me)} variant="primary" size="sm">
                {t('nav.open')}
              </ButtonLink>
            ) : (
              <>
                <ButtonLink to="/login" variant="quiet" size="sm" className="max-sm:hidden">
                  {t('nav.login')}
                </ButtonLink>
                <ButtonLink to="/register" size="sm" variant="primary" className="max-sm:hidden">
                  {t('nav.register')}
                </ButtonLink>
              </>
            )}
            <MobileMenu />
          </div>
        </div>
      </header>
      <main id="main" className={cx('frame flex flex-1 flex-col', !bare && 'frame-pad py-10 sm:py-14')}>
        <Page />
      </main>
      <footer className="border-t border-line bg-surface">
        <div className="frame frame-pad grid gap-x-12 gap-y-8 py-12 sm:grid-cols-[1.4fr_1fr_1fr]">
          <div className="max-w-sm">
            <Home />
            <p className="mt-3 text-[0.92rem] text-ink-2">{t('footer.about')}</p>
          </div>
          <FooterLinks title={t('nav.product')} links={PRODUCT.map((p) => [p.to, p.label])} />
          <FooterLinks title={t('footer.more')} links={[...PUBLIC, ['/privacy', 'footer.privacy']]} />
        </div>
      </footer>
    </div>
  )
}
function FooterLinks({ title, links }: { title: string; links: (readonly [string, string])[] }) {
  const { t } = useTranslation()
  return (
    <nav aria-label={title}>
      <p className="mb-3 text-[0.88rem] font-semibold">{title}</p>
      <ul className="space-y-2 text-[0.92rem]">
        {links.map(([to, k]) => (
          <li key={to}>
            <Link to={to} className="link link-quiet">
              {t(k)}
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  )
}

// ---- signed in --------------------------------------------------------------------------------------------------------

type Item = { to: string; label: string; icon: LucideIcon; end?: boolean }
const PERSONAL: Item[] = [
  { to: '/check', label: 'nav.check', icon: ScanSearch },
  { to: '/history', label: 'nav.history', icon: History },
  { to: '/radar', label: 'nav.radar', icon: Radar },
  { to: '/family', label: 'nav.family', icon: Users },
  { to: '/first-aid', label: 'nav.aid', icon: LifeBuoy },
]
/** Watching the same account arrive from several banks needs four of them: three that pay and one that is warned. */
const ORG_ITEMS: { section: OrgSection; label: string; icon: LucideIcon }[] = [
  { section: 'overview', label: 'org.overview', icon: LayoutDashboard },
  { section: 'live', label: 'org.live', icon: Network },
  { section: 'alerts', label: 'org.alerts', icon: Siren },
  { section: 'checks', label: 'org.checks', icon: ListChecks },
  { section: 'simulator', label: 'org.simulator', icon: Smartphone },
  { section: 'keys', label: 'org.keys', icon: KeyRound },
  { section: 'docs', label: 'org.docs', icon: BookOpen },
  { section: 'team', label: 'org.team', icon: Users },
  { section: 'billing', label: 'org.billing', icon: ReceiptText },
  { section: 'settings', label: 'org.settings', icon: Settings },
]
export const orgItems = (o: Org, orgs: Org[] = []): Item[] =>
  ORG_ITEMS.filter((i) => mayOpen(i.section, o, orgs)).map(({ section, label, icon }) => ({
    to: section === 'overview' ? `/org/${o.id}` : `/org/${o.id}/${section}`,
    label,
    icon,
    end: section === 'overview',
  }))
const ADMIN: Item[] = [
  { to: '/admin', label: 'admin.campaigns', icon: Megaphone, end: true },
  { to: '/admin/reports', label: 'admin.reports', icon: MessageSquareWarning },
  { to: '/admin/disputes', label: 'admin.disputes', icon: Scale },
  { to: '/admin/indicators', label: 'admin.indicators', icon: Fingerprint },
  { to: '/admin/audit', label: 'admin.audit', icon: ScrollText },
]
const ADMIN_ONLY: Item[] = [
  { to: '/admin/people', label: 'admin.people', icon: Users },
  { to: '/admin/system', label: 'admin.system', icon: ServerCog },
]
export function useWorkspace() {
  const me = useMe()
  const { pathname } = useLocation()
  const { orgId } = useParams()
  const staff = isStaff(me?.user.roles ?? [])
  const org = me?.account?.organizations.find((o) => o.id === orgId)
  if (pathname.startsWith('/admin') && staff)
    return { kind: 'admin' as const, name: undefined, items: me!.user.roles.includes('ADMIN') ? [...ADMIN, ...ADMIN_ONLY] : ADMIN }
  if (org) return { kind: 'org' as const, name: org.name, items: orgItems(org, me!.account!.organizations) }
  return { kind: 'personal' as const, name: undefined, items: PERSONAL }
}

export function AppLayout() {
  useRouteFocus()
  const { t } = useTranslation()
  const me = useMe()!
  const workspace = useWorkspace()
  const [palette, setPalette] = useState(false)
  const inbox = useQuery({
    queryKey: ['inbox'],
    queryFn: ({ signal }) => get<Inbox>('/api/v1/notifications', signal),
    refetchInterval: 30_000,
  })
  const unread = inbox.data?.unread ?? me.unread ?? 0
  const strip = useRef<HTMLElement>(null)
  const { pathname } = useLocation()
  useEffect(() => {
    strip.current?.querySelector('[aria-current]')?.scrollIntoView?.({ block: 'nearest', inline: 'center' })
  }, [pathname])
  useEffect(() => {
    const on = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault()
        setPalette((o) => !o)
      }
    }
    window.addEventListener('keydown', on)
    return () => window.removeEventListener('keydown', on)
  }, [])
  return (
    <div className="min-h-dvh lg:grid lg:grid-cols-[15.5rem_1fr]">
      <Skip />
      <aside className="sticky top-0 flex h-dvh flex-col border-e border-line bg-surface max-lg:hidden">
        <div className="flex h-15 shrink-0 items-center border-b border-line px-4">
          <Home />
        </div>
        <div className="flex min-h-0 flex-1 flex-col overflow-y-auto p-3">
          <Switcher />
          <nav aria-label={t('nav.main')} className="mt-3 flex flex-col gap-0.5">
            {workspace.items.map((i) => (
              <NavLink
                key={i.to}
                to={i.to}
                end={i.end}
                className={({ isActive }) =>
                  cx(
                    'flex min-h-10 items-center gap-3 rounded-md px-3 text-[0.94rem] font-medium transition-colors',
                    isActive ? 'bg-accent-soft text-ink [&_svg]:text-accent' : 'text-ink-2 hover:bg-sunken hover:text-ink',
                  )
                }
              >
                <i.icon className="size-4.5" aria-hidden />
                {t(i.label)}
              </NavLink>
            ))}
          </nav>
        </div>
      </aside>
      <div className="flex min-w-0 flex-col">
        <header className="sticky top-0 z-(--z-header) flex h-15 shrink-0 items-center gap-2 border-b border-line bg-surface px-4 sm:px-6 lg:px-8">
          <div className="flex min-w-0 items-center gap-1 lg:hidden">
            <Home mark={hasWorkspaces(me)} />
            <Switcher compact />
          </div>
          <button
            type="button"
            onClick={() => setPalette(true)}
            className="flex min-h-9 w-72 items-center gap-2.5 rounded-md border border-line bg-bg px-3 text-[0.9rem] text-ink-2 transition-colors hover:border-ink-2 max-lg:hidden"
          >
            <Search className="size-4" aria-hidden />
            {t('common.search')}
            <kbd className="ltr-data ms-auto whitespace-nowrap rounded-sm border border-line bg-surface px-1.5 text-[0.72rem]">Ctrl K</kbd>
          </button>
          <div className="ms-auto flex shrink-0 items-center gap-0.5">
            {workspace.kind === 'personal' && <ChecksUsed />}
            <span className="max-sm:hidden lg:hidden">
              <IconButton label={t('palette.open')} onClick={() => setPalette(true)}>
                <Search className="size-4.5" />
              </IconButton>
            </span>
            <span className="max-sm:hidden">
              <Preferences />
            </span>
            <Link
              to="/notifications"
              aria-label={unread ? t('nav.unread', { count: unread }) : t('nav.notifications')}
              className="relative grid size-10 place-items-center rounded-md text-ink-2 hover:bg-muted-soft hover:text-ink"
            >
              <Bell className="size-4.5" />
              {unread > 0 && (
                <span className="absolute end-1 top-1 grid h-4 min-w-4 place-items-center rounded-sm bg-saffron px-1 text-[0.68rem] font-bold leading-none text-on-saffron">
                  {unread > 9 ? '9+' : unread}
                </span>
              )}
            </Link>
            <UserMenu onSearch={() => setPalette(true)} />
          </div>
        </header>
        {workspace.kind !== 'personal' && <SectionMenu items={workspace.items} />}
        {workspace.kind !== 'personal' && (
          <nav
            aria-label={t('nav.section')}
            ref={strip}
            className="hidden shrink-0 gap-1 overflow-x-auto border-b border-line bg-surface px-3 [scrollbar-width:none] sm:max-lg:flex"
          >
            {workspace.items.map((i) => (
              <NavLink
                key={i.to}
                to={i.to}
                end={i.end}
                className={({ isActive }) =>
                  cx(
                    'whitespace-nowrap border-b-2 px-3 py-2.5 text-[0.92rem] font-medium',
                    isActive ? 'border-accent text-ink' : 'border-transparent text-ink-2',
                  )
                }
              >
                {t(i.label)}
              </NavLink>
            ))}
          </nav>
        )}
        <main id="main" className="min-w-0 flex-1 px-4 pb-28 pt-5 sm:px-6 sm:pt-6 lg:px-8 lg:pb-12">
          <Page />
        </main>
        <nav
          aria-label={t('nav.main')}
          className="fixed inset-x-0 bottom-0 z-(--z-header) grid grid-cols-5 border-t border-line bg-surface pb-[env(safe-area-inset-bottom)] lg:hidden"
        >
          {(
            [
              ['/history', 'nav.historyShort'],
              ['/radar', 'nav.radarShort'],
              ['/check', 'nav.checkShort'],
              ['/family', 'nav.familyShort'],
              ['/first-aid', 'nav.aidShort'],
            ] as const
          ).map(([to, label]) => {
            const Icon = PERSONAL.find((p) => p.to === to)!.icon
            const main = to === '/check'
            return (
              <NavLink
                key={to}
                to={to}
                className={({ isActive }) =>
                  cx(
                    'flex min-h-16 min-w-0 flex-col items-center justify-center gap-0.5 text-[0.74rem] font-medium leading-tight',
                    isActive ? 'text-accent' : 'text-ink-2',
                  )
                }
              >
                <span className={cx('grid h-8 w-12 place-items-center rounded-md', main && 'bg-accent text-on-accent')}>
                  <Icon className="size-5" aria-hidden />
                </span>
                {t(label)}
              </NavLink>
            )
          })}
        </nav>
      </div>
      <Palette open={palette} onClose={() => setPalette(false)} />
    </div>
  )
}

/** Ten sections do not fit on a phone: the current one is named, and one tap shows them all. */
function SectionMenu({ items }: { items: Item[] }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const here = items.find((i) => !i.end && pathname.startsWith(i.to)) ?? items[0]!
  return (
    <nav aria-label={t('nav.section')} className="border-b border-line bg-surface px-4 py-2 sm:hidden">
      <Menu
        align="start"
        trigger={
          <button type="button" className="flex min-h-11 w-full items-center gap-3 rounded-md bg-sunken px-3 text-start font-semibold">
            <here.icon className="size-4.5 shrink-0 text-accent" aria-hidden />
            <span className="min-w-0 flex-1 truncate">{t(here.label)}</span>
            <ChevronDown className="size-4 shrink-0 text-ink-2" aria-hidden />
          </button>
        }
      >
        {items.map((i) => (
          <MenuItem key={i.to} onSelect={() => navigate(i.to)} aria-current={i === here ? 'page' : undefined} className="min-w-64">
            <i.icon className="size-4.5" aria-hidden />
            <span className="flex-1">{t(i.label)}</span>
            {i === here && <Check className="size-4 text-accent" aria-hidden />}
          </MenuItem>
        ))}
      </Menu>
    </nav>
  )
}

const hasWorkspaces = (me: Me) => !!me.account?.organizations.length || isStaff(me.user.roles)

function Switcher({ compact }: { compact?: boolean }) {
  const { t } = useTranslation()
  const me = useMe()!
  const navigate = useNavigate()
  const w = useWorkspace()
  const orgs = me.account?.organizations ?? []
  const staff = isStaff(me.user.roles)
  if (!hasWorkspaces(me)) return null
  const Kind = { personal: User, admin: ShieldCheck, org: Building2 }[w.kind]
  const name =
    w.kind === 'personal' ? t(compact ? 'workspace.me' : 'workspace.personal') : w.kind === 'admin' ? t('workspace.admin') : w.name
  return (
    <Menu
      align="start"
      trigger={
        <button
          type="button"
          className={cx(
            'flex min-h-11 min-w-0 max-w-full items-center gap-2 rounded-md px-2 text-start hover:bg-sunken',
            !compact && 'w-full border border-line',
          )}
          aria-label={t('workspace.switch', { name: name ?? '' })}
        >
          <span className={cx('grid size-7 shrink-0 place-items-center rounded-sm bg-band text-on-band', compact && 'max-sm:hidden')}>
            <Kind className="size-4" aria-hidden />
          </span>
          <bdi className={cx('min-w-0 flex-1 truncate text-[0.94rem] font-semibold', compact && 'sm:max-w-56')}>{name}</bdi>
          <ChevronsUpDown className="size-4 shrink-0 text-ink-2" aria-hidden />
        </button>
      }
    >
      {orgs.length > 0 && (
        <>
          <MenuLabel>{t('workspace.orgs')}</MenuLabel>
        </>
      )}
      {orgs.map((o) => (
        <MenuItem key={o.id} onSelect={() => navigate(`/org/${o.id}`)}>
          <Building2 className="size-4.5" />
          <bdi>{o.name}</bdi>
        </MenuItem>
      ))}
      {orgs.length > 0 && <MenuLine />}
      <MenuItem onSelect={() => navigate('/check')}>
        <User className="size-4.5" />
        {t('workspace.personal')}
      </MenuItem>
      {staff && (
        <>
          <MenuLine />
          <MenuItem onSelect={() => navigate('/admin')}>
            <ShieldCheck className="size-4.5" />
            {t('workspace.admin')}
          </MenuItem>
        </>
      )}
      <MenuLine />
      <MenuItem onSelect={() => navigate('/orgs/new')}>
        <Plus className="size-4.5" />
        {t('workspace.new')}
      </MenuItem>
    </Menu>
  )
}

export function useLogout() {
  const client = useQueryClient()
  const navigate = useNavigate()
  return useAct(() => api('POST', '/api/v1/auth/logout'), {
    onSuccess: () => {
      navigate('/')
      client.clear()
      void client.invalidateQueries({ queryKey: SESSION })
    },
  })
}
function UserMenu({ onSearch }: { onSearch: () => void }) {
  const { t, i18n } = useTranslation()
  const dark = useTheme().resolved === 'dark'
  const me = useMe()!
  const navigate = useNavigate()
  const logout = useLogout()
  return (
    <Menu
      trigger={
        <button type="button" aria-label={t('nav.account')} className="ms-1 grid size-10 place-items-center rounded-md">
          <span className="grid size-8.5 place-items-center rounded-md bg-accent-soft text-[0.92rem] font-bold uppercase">
            {me.user.name.slice(0, 1)}
          </span>
        </button>
      }
    >
      <div className="px-3 py-2">
        <bdi className="block font-semibold">{me.user.name}</bdi>
        <span className="ltr-data text-[0.84rem] text-ink-2">{me.user.email}</span>
      </div>
      <MenuLine />
      {/* What the bar has no room for on a phone. */}
      <div className="sm:hidden">
        <MenuItem onSelect={onSearch}>
          <Search className="size-4.5" aria-hidden />
          {t('palette.open')}
        </MenuItem>
        <MenuItem onSelect={() => setTheme(dark ? 'light' : 'dark')}>
          {dark ? <Sun className="size-4.5" aria-hidden /> : <Moon className="size-4.5" aria-hidden />}
          {t(dark ? 'nav.toLight' : 'nav.toDark')}
        </MenuItem>
        <MenuLine />
        <MenuLabel>{t('nav.language')}</MenuLabel>
        <div className="grid grid-cols-2">
          {LANGUAGES.map((l) => (
            <MenuItem key={l.code} onSelect={() => void setLanguage(l.code)} lang={l.code} className="justify-between">
              {l.label}
              {i18n.language === l.code && <Check className="size-4 text-accent" aria-hidden />}
            </MenuItem>
          ))}
        </div>
        <MenuLine />
      </div>
      <MenuItem onSelect={() => navigate('/settings')}>
        <Settings className="size-4.5" />
        {t('nav.settings')}
      </MenuItem>
      {!me.account?.organizations.length && (
        <MenuItem onSelect={() => navigate('/orgs/new')}>
          <Building2 className="size-4.5" />
          {t('workspace.new')}
        </MenuItem>
      )}
      <MenuItem onSelect={() => logout.mutate()}>
        <LogOut className="size-4.5 rtl:-scale-x-100" />
        {t('nav.logout')}
      </MenuItem>
    </Menu>
  )
}

/** Radar, first aid and pricing are the same pages for everyone, inside whichever frame the visitor is using. */
export function AdaptiveLayout() {
  const { data, isPending } = useBootstrap()
  if (isPending) return null
  return data?.me ? <AppLayout /> : <PublicLayout />
}
