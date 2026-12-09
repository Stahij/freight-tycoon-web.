const CACHE = 'freight-tycoon-static-v2';
const FILES = ['./','./index.html','./styles.css','./src/app.js','./src/game.js','./manifest.webmanifest','./icon.svg'];
const STATIC_URLS = new Set(FILES.map(file => new URL(file, self.registration.scope).href));
const INDEX_URL = new URL('./index.html', self.registration.scope).href;

self.addEventListener('install', event => {
  event.waitUntil(caches.open(CACHE).then(cache => cache.addAll([...STATIC_URLS])));
  self.skipWaiting();
});

self.addEventListener('activate', event => {
  event.waitUntil(
    caches.keys().then(keys => Promise.all(
      keys.filter(key => key !== CACHE).map(key => caches.delete(key))
    ))
  );
  self.clients.claim();
});

self.addEventListener('fetch', event => {
  const request = event.request;
  if (request.method !== 'GET' || !STATIC_URLS.has(request.url)) return;

  event.respondWith((async () => {
    const cache = await caches.open(CACHE);
    const cached = await cache.match(request);
    try {
      const response = await fetch(request);
      if (response.ok) await cache.put(request, response.clone());
      return response;
    } catch {
      if (cached) return cached;
      if (request.mode === 'navigate') {
        const fallback = await cache.match(INDEX_URL);
        if (fallback) return fallback;
      }
      return Response.error();
    }
  })());
});
