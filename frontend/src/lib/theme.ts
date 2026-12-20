import { useSyncExternalStore } from 'react'

export type ThemeChoice = 'system' | 'light' | 'dark'
const media = window.matchMedia?.('(prefers-color-scheme: dark)')
const listeners = new Set<() => void>()
const choice = (): ThemeChoice => {
  const v = localStorage.getItem('fiq-theme')
  return v === 'light' || v === 'dark' ? v : 'system'
}
const resolved = () => (choice() === 'system' ? (media?.matches ? 'dark' : 'light') : choice())
function apply() {
  document.documentElement.dataset.theme = resolved()
  listeners.forEach((l) => l())
}
media?.addEventListener('change', apply)
export function setTheme(t: ThemeChoice) {
  if (t === 'system') localStorage.removeItem('fiq-theme')
  else localStorage.setItem('fiq-theme', t)
  apply()
}
const subscribe = (l: () => void) => {
  listeners.add(l)
  return () => listeners.delete(l)
}
export const useTheme = () => ({ choice: useSyncExternalStore(subscribe, choice), resolved: useSyncExternalStore(subscribe, resolved) })
