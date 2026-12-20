import { useEffect, useState } from 'react'

/** What another app shared, left on this device by sw.js. Reading it removes it. */
export interface Shared {
  text: string
  file?: File
}
export async function takeShared(): Promise<Shared | undefined> {
  if (!('caches' in window)) return undefined
  const box = await caches.open('fiq-share')
  const [text, file] = await Promise.all([box.match('/share/text'), box.match('/share/file')])
  await caches.delete('fiq-share')
  if (!text && !file) return undefined
  return {
    text: text ? await text.text() : '',
    file:
      file &&
      new File([await file.blob()], decodeURIComponent(file.headers.get('X-Name') ?? 'fiq'), {
        type: file.headers.get('Content-Type') ?? '',
      }),
  }
}

interface InstallEvent extends Event {
  prompt: () => Promise<void>
}
let install: InstallEvent | undefined
const changed = new Set<() => void>()
/** Called once at start: the browser offers installation a single time and early. */
export function prepareDevice() {
  if ('serviceWorker' in navigator && window.isSecureContext) void navigator.serviceWorker.register('/sw.js').catch(() => undefined)
  addEventListener('beforeinstallprompt', (e) => {
    e.preventDefault()
    install = e as InstallEvent
    changed.forEach((f) => f())
  })
  addEventListener('appinstalled', () => {
    install = undefined
    changed.forEach((f) => f())
  })
}
/** Asks the browser to add fiQ to the home screen, when it offers that. */
export function useInstall(): (() => void) | undefined {
  const [, redraw] = useState(0)
  useEffect(() => {
    const f = () => redraw((n) => n + 1)
    changed.add(f)
    return () => void changed.delete(f)
  }, [])
  return install && (() => void install?.prompt())
}

/** iPhones cannot send content to a web app, so people there are told the way that works for them. */
export const isApple = /iPhone|iPad|Macintosh/.test(navigator.userAgent) && navigator.maxTouchPoints > 1
export const isInstalled = () => window.matchMedia?.('(display-mode: standalone)').matches

export const canPaste = () => window.isSecureContext && typeof navigator.clipboard?.readText === 'function'

/** Reads text aloud with a voice of the device. Undefined when there is none for this language. */
export function useSpeech(language: string) {
  const [voice, setVoice] = useState<SpeechSynthesisVoice>()
  const [speaking, setSpeaking] = useState(false)
  useEffect(() => {
    const engine = window.speechSynthesis
    if (!engine) return
    const prefix = language === 'ary' ? 'ar' : language
    const find = () => {
      const all = engine.getVoices().filter((v) => v.lang.toLowerCase().startsWith(prefix))
      setVoice(all.find((v) => v.lang.toUpperCase().endsWith('MA')) ?? all[0])
    }
    find()
    engine.addEventListener?.('voiceschanged', find)
    return () => {
      engine.removeEventListener?.('voiceschanged', find)
      engine.cancel()
    }
  }, [language])
  if (!voice) return undefined
  return {
    speaking,
    toggle: (text: string) => {
      speechSynthesis.cancel()
      if (speaking) return setSpeaking(false)
      const say = new SpeechSynthesisUtterance(text)
      say.voice = voice
      say.lang = voice.lang
      say.rate = 0.95
      say.onend = say.onerror = () => setSpeaking(false)
      setSpeaking(true)
      speechSynthesis.speak(say)
    },
  }
}
