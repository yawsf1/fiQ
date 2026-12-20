import i18next from 'i18next'
import { initReactI18next } from 'react-i18next'
import { setApiLanguage } from './api'

export const LANGUAGES = [
  { code: 'ary', label: 'الدارجة', short: 'الدارجة' },
  { code: 'ar', label: 'العربية', short: 'العربية' },
  { code: 'fr', label: 'Français', short: 'FR' },
  { code: 'en', label: 'English', short: 'EN' },
] as const
export type Language = (typeof LANGUAGES)[number]['code']
export const isArabic = (language: string) => language === 'ar' || language === 'ary'
const bundles = {
  en: () => import('@/locales/en.json'),
  fr: () => import('@/locales/fr.json'),
  ar: () => import('@/locales/ar.json'),
  ary: () => import('@/locales/ary.json'),
}

async function load(language: Language) {
  if (!i18next.hasResourceBundle(language, 'translation'))
    i18next.addResourceBundle(language, 'translation', (await bundles[language]()).default)
}

export async function startI18n() {
  const language = (document.documentElement.lang || 'fr') as Language
  await i18next.use(initReactI18next).init({
    lng: language,
    fallbackLng: false,
    keySeparator: false,
    nsSeparator: false,
    interpolation: { escapeValue: false },
    resources: {},
  })
  // Browsers have no plural rules for Darija and would borrow those of the device; it counts like Arabic.
  const plurals = i18next.services.pluralResolver as { getRule: (code: string, options?: object) => unknown }
  const rule = plurals.getRule.bind(plurals)
  plurals.getRule = (code, options) => rule(code === 'ary' ? 'ar' : code, options)
  await load(language)
  apply(language)
  await i18next.changeLanguage(language)
}

function apply(language: Language) {
  document.documentElement.lang = language
  document.documentElement.dir = isArabic(language) ? 'rtl' : 'ltr'
  setApiLanguage(language)
}

export async function setLanguage(language: Language) {
  await load(language)
  localStorage.setItem('fiq-lang', language)
  apply(language)
  await i18next.changeLanguage(language)
}
