// Receives what other apps share with fiQ. The content stays on this device until the page picks it up; nothing else is
// intercepted or stored, so the site is always the current one.
self.addEventListener('install', () => self.skipWaiting())
self.addEventListener('activate', (e) => e.waitUntil(self.clients.claim()))
self.addEventListener('fetch', (e) => {
  if (e.request.method !== 'POST' || new URL(e.request.url).pathname !== '/share') return
  e.respondWith(
    (async () => {
      const form = await e.request.formData()
      const box = await caches.open('fiq-share')
      const text = [...new Set(['title', 'text', 'url'].map((k) => String(form.get(k) || '').trim()).filter(Boolean))].join('\n')
      await box.put('/share/text', new Response(text))
      const file = form.get('file')
      if (file && file.size) {
        await box.put(
          '/share/file',
          new Response(file, { headers: { 'Content-Type': file.type, 'X-Name': encodeURIComponent(file.name) } }),
        )
      }
      return Response.redirect('/share', 303)
    })(),
  )
})
