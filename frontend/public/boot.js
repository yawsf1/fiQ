// Runs before first paint so neither theme nor direction flashes. External file: the CSP forbids inline scripts.
;(function () {
  var d = document.documentElement
  var get = function (k) {
    try {
      return localStorage.getItem(k)
    } catch (e) {
      return null
    }
  }
  var theme = get('fiq-theme')
  if (theme !== 'light' && theme !== 'dark') theme = matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
  d.dataset.theme = theme
  var lang = get('fiq-lang') || (navigator.language || 'fr').split('-')[0]
  if (['en', 'fr', 'ar', 'ary'].indexOf(lang) < 0) lang = 'fr'
  d.lang = lang
  d.dir = lang === 'ar' || lang === 'ary' ? 'rtl' : 'ltr'
})()
