// Keeps the app itself on the phone, so that it opens in a shed with no signal. It never sees the
// inventory. Publishing replaces the version below, which is what makes phones fetch the new files.

const VERSION = 'dev'
const CACHE = `shedload-app-${VERSION}`
const FILES = [
  './', 'app.css', 'manifest.webmanifest', 'icons/icon-180.png', 'icons/icon-192.png', 'icons/icon-512.png',
  'js/main.js', 'js/ui.js', 'js/store.js', 'js/inventory.js', 'js/lists.js', 'js/import.js', 'js/backup.js',
  'js/sticker.js', 'js/decider.js', 'js/camera.js', 'js/photos.js',
  'vendor/zxing/zxing-reader.js', 'vendor/zxing/zxing_reader.wasm',
]

self.addEventListener('install', (event) => {
  // All or nothing, so that old and new files never mix.
  event.waitUntil(caches.open(CACHE).then((cache) => cache.addAll(FILES.map((file) => new Request(file, { cache: 'reload' })))))
})

self.addEventListener('activate', (event) => {
  event.waitUntil((async () => {
    for (const name of await caches.keys()) if (name.startsWith('shedload-app-') && name !== CACHE) await caches.delete(name)
    await self.clients.claim()
  })())
})

self.addEventListener('message', (event) => {
  if (event.data === 'use the new version') self.skipWaiting()
})

self.addEventListener('fetch', (event) => {
  if (event.request.method !== 'GET' || !event.request.url.startsWith(self.registration.scope)) return
  event.respondWith((async () => {
    const cache = await caches.open(CACHE)
    const page = event.request.mode === 'navigate' ? './' : event.request
    return (await cache.match(page, { ignoreSearch: true })) ?? fetch(event.request)
  })())
})
