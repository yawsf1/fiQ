import { useQuery } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { Dialog as RxDialog } from 'radix-ui'
import { useDeferredValue, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import { cx } from '@/design/cx'
import { get, query, type CampaignSummary, type Page } from '@/lib/api'
import { useMe } from '@/lib/session'
import { orgItems } from './shell'

/** Ctrl K: type where you want to go, or the name of a scam. */
export function Palette({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { t } = useTranslation()
  const me = useMe()
  const navigate = useNavigate()
  const [text, setText] = useState('')
  const [at, setAt] = useState(0)
  const q = useDeferredValue(text.trim())
  useEffect(() => {
    if (open) setText('')
  }, [open])
  useEffect(() => setAt(0), [q])
  const found = useQuery({
    queryKey: ['public', 'palette', q],
    enabled: open && q.length > 1,
    queryFn: ({ signal }) => get<Page<CampaignSummary>>(`/api/v1/public/campaigns${query({ q, size: 5 })}`, signal),
  })
  const staff = me?.user.roles.some((r) => r === 'MODERATOR' || r === 'ADMIN')
  const places = [
    ...['check', 'history', 'radar', 'family', 'aid', 'notifications', 'settings', 'pricing', 'how'].map((k) => ({
      to: { aid: '/first-aid', how: '/how-it-works' }[k] ?? `/${k}`,
      name: t(`nav.${k}`),
      group: '',
    })),
    ...(me?.account?.organizations ?? []).flatMap((o, _, all) =>
      orgItems(o, all).map((i) => ({ to: i.to, name: t(i.label), group: o.name })),
    ),
    ...(staff ? [{ to: '/admin', name: t('admin.campaigns'), group: t('workspace.admin') }] : []),
  ].filter((p) => !q || `${p.name} ${p.group}`.toLocaleLowerCase().includes(q.toLocaleLowerCase()))
  const items = [
    ...places.slice(0, q ? 8 : 9),
    ...(q.length > 1 ? (found.data?.items ?? []) : []).map((c) => ({ to: `/radar/${c.id}`, name: c.name, group: t('nav.radar') })),
  ]
  const go = (to: string) => {
    onClose()
    navigate(to)
  }
  return (
    <RxDialog.Root open={open} onOpenChange={(v) => !v && onClose()}>
      <RxDialog.Portal>
        <RxDialog.Overlay className="fixed inset-0 z-(--z-overlay) bg-scrim" />
        <RxDialog.Content
          aria-describedby={undefined}
          className="fixed inset-x-4 top-[12vh] z-(--z-overlay) mx-auto max-w-xl overflow-hidden rounded-lg bg-surface shadow-3 animate-[pop_.14s_var(--ease-out)]"
        >
          <RxDialog.Title className="sr-only">{t('palette.open')}</RxDialog.Title>
          <div className="flex items-center gap-3 border-b border-line px-5">
            <Search className="size-5 text-ink-2" aria-hidden />
            <input
              autoFocus
              role="combobox"
              aria-expanded
              aria-controls="palette-list"
              aria-activedescendant={items[at] ? `palette-${at}` : undefined}
              aria-label={t('palette.open')}
              className="min-h-14 flex-1 bg-transparent text-[1.05rem] outline-none"
              placeholder={t('palette.placeholder')}
              value={text}
              maxLength={80}
              onChange={(e) => setText(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
                  e.preventDefault()
                  setAt((i) => (i + (e.key === 'ArrowDown' ? 1 : -1) + items.length) % Math.max(1, items.length))
                } else if (e.key === 'Enter' && items[at]) go(items[at].to)
              }}
            />
          </div>
          <ul id="palette-list" role="listbox" aria-label={t('palette.open')} className="max-h-[50vh] overflow-y-auto p-2">
            {items.map((i, n) => (
              <li
                key={i.to + n}
                id={`palette-${n}`}
                role="option"
                aria-selected={n === at}
                onMouseEnter={() => setAt(n)}
                onClick={() => go(i.to)}
                className={cx(
                  'flex min-h-11 cursor-pointer items-center justify-between gap-4 rounded-sm px-3',
                  n === at && 'bg-accent-soft',
                )}
              >
                <bdi className="font-medium">{i.name}</bdi>
                <bdi className="truncate text-[0.88rem] text-ink-2">{i.group}</bdi>
              </li>
            ))}
            {items.length === 0 && <li className="px-3 py-6 text-center text-ink-2">{t('palette.nothing')}</li>}
          </ul>
        </RxDialog.Content>
      </RxDialog.Portal>
    </RxDialog.Root>
  )
}
