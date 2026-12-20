import { CircleAlert, CircleCheck, X } from 'lucide-react'
import { useSyncExternalStore } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorText } from './ui'

type Item = { id: number; kind: 'done' | 'error'; content: unknown }
let items: Item[] = []
let next = 1
const listeners = new Set<() => void>()
const emit = (list: Item[]) => {
  items = list
  listeners.forEach((l) => l())
}
const dismiss = (id: number) => emit(items.filter((i) => i.id !== id))
function push(kind: Item['kind'], content: unknown) {
  const id = next++
  emit([...items.slice(-2), { id, kind, content }])
  setTimeout(() => dismiss(id), kind === 'error' ? 8000 : 4000)
}
/** The single channel for transient feedback. `done` takes a translation key, `error` any thrown value. */
export const toast = { done: (key: string) => push('done', key), error: (error: unknown) => push('error', error) }

export function Toaster() {
  const { t } = useTranslation()
  const text = useErrorText()
  const list = useSyncExternalStore(
    (l) => {
      listeners.add(l)
      return () => listeners.delete(l)
    },
    () => items,
  )
  return (
    <div
      role="region"
      aria-live="polite"
      aria-label={t('common.messages')}
      className="pointer-events-none fixed inset-x-4 bottom-24 z-(--z-toast) flex flex-col items-center gap-2 lg:bottom-6"
    >
      {list.map((i) => (
        <div
          key={i.id}
          className="rise pointer-events-auto flex w-full max-w-md items-center gap-3 rounded-md bg-ink py-2 pe-2 ps-4 text-bg shadow-3"
        >
          {i.kind === 'done' ? (
            <CircleCheck className="size-5 shrink-0" aria-hidden />
          ) : (
            <CircleAlert className="size-5 shrink-0 text-saffron" aria-hidden />
          )}
          <span className="flex-1 text-[0.95rem]">{i.kind === 'done' ? t(i.content as string) : text(i.content)}</span>
          <button
            type="button"
            onClick={() => dismiss(i.id)}
            aria-label={t('common.close')}
            className="grid size-9 place-items-center rounded-sm hover:bg-ink-2"
          >
            <X className="size-4" />
          </button>
        </div>
      ))}
    </div>
  )
}
