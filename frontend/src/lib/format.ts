import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { isArabic } from './i18n'

/** Western digits in every language: phone numbers, amounts and codes are written that way in Morocco. */
const locale = (l: string) => ({ ar: 'ar-MA-u-nu-latn', ary: 'ar-MA-u-nu-latn', fr: 'fr-MA', en: 'en-GB' })[l] ?? 'fr-MA'

/** Browsers cannot say "5 minutes ago" in Darija. */
const DARIJA = {
  minute: ['دقيقة', 'جوج دقايق', 'دقايق', 'دقيقة'],
  hour: ['ساعة', 'ساعتين', 'سوايع', 'ساعة'],
  day: ['نهار', 'يومين', 'أيام', 'يوم'],
} as const
export function darijaAgo(value: number, unit: keyof typeof DARIJA) {
  const n = Math.abs(value)
  if (n === 0) return 'دابا'
  const [one, two, few, many] = DARIJA[unit]
  const amount = n === 1 ? one : n === 2 ? two : `${n} ${n <= 10 ? few : many}`
  return value < 0 ? `هادي ${amount}` : `من هنا ل${/^\d/.test(amount) ? ' ' : ''}${amount}`
}

export function useFormat() {
  const { i18n } = useTranslation()
  return useMemo(() => {
    const l = locale(i18n.language)
    const number = new Intl.NumberFormat(l)
    const percent = new Intl.NumberFormat(l, { style: 'percent', maximumFractionDigits: 0 })
    const share = new Intl.NumberFormat(l, { style: 'percent', maximumFractionDigits: 1 })
    const day = new Intl.DateTimeFormat(l, { day: 'numeric', month: 'short', timeZone: 'UTC' })
    const dayYear = new Intl.DateTimeFormat(l, { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' })
    const month = new Intl.DateTimeFormat(l, { month: 'short', year: 'numeric', timeZone: 'UTC' })
    const compact = new Intl.NumberFormat(l, { notation: 'compact', maximumSignificantDigits: 2 })
    const date = new Intl.DateTimeFormat(l, { day: 'numeric', month: 'long', year: 'numeric' })
    const dateTime = new Intl.DateTimeFormat(l, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })
    const time = new Intl.DateTimeFormat(l, { hour: '2-digit', minute: '2-digit', second: '2-digit' })
    const words = new Intl.RelativeTimeFormat(l, { numeric: 'auto' })
    const relative = {
      format: (n: number, unit: 'minute' | 'hour' | 'day') => (i18n.language === 'ary' ? darijaAgo(n, unit) : words.format(n, unit)),
    }
    return {
      number: (n: number) => number.format(n),
      /** A few cases out of many are not nothing. */
      percent: (n: number) => (n > 0 && n < 0.005 ? `< ${percent.format(0.01)}` : percent.format(n)),
      /** A published figure, kept as precise as its source. */
      share: (n: number) => share.format(n),
      mad: (n: number) => `${number.format(n)} ${isArabic(i18n.language) ? 'درهم' : 'MAD'}`,
      compact: (n: number) => compact.format(n),
      /** Calendar days without a time: shown as written, whatever the reader's time zone. */
      day: (d: string) => day.format(new Date(d)),
      dayYear: (d: string) => dayYear.format(new Date(d)),
      month: (d: string) => month.format(new Date(d)),
      date: (d: string) => date.format(new Date(d)),
      dateTime: (d: string) => dateTime.format(new Date(d)),
      time: (d: string) => time.format(new Date(d)),
      ago: (d: string) => {
        const s = (new Date(d).getTime() - Date.now()) / 1000
        const a = Math.abs(s)
        if (a < 60) return relative.format(0, 'minute')
        if (a < 3600) return relative.format(Math.round(s / 60), 'minute')
        if (a < 86400) return relative.format(Math.round(s / 3600), 'hour')
        if (a < 86400 * 30) return relative.format(Math.round(s / 86400), 'day')
        return date.format(new Date(d))
      },
    }
  }, [i18n.language])
}
