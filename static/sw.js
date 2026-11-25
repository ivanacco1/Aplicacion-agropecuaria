const CACHE_NAME = 'agrostock-v7';
const STATIC_ASSETS = [
  '/',
  '/static/css/tailwind.bundle.css?v=1.0.0',
  '/static/styles.css',
  '/static/manifest.json',
  '/static/vendor/lucide.min.js',
  '/static/vendor/chart.umd.min.js',
  '/static/js/main.js',
  '/static/js/api.js',
  '/static/js/state.js',
  '/static/js/utils/helpers.js',
  '/static/js/utils/sound.js',
  '/static/js/utils/offlineQueue.js',
  '/static/js/modules/ui.js',
  '/static/js/modules/manga.js',
  '/static/js/modules/paddocks.js',
  '/static/js/modules/animals.js',
  '/static/js/modules/dispatches.js',
  '/static/js/modules/economics.js',
  '/static/js/modules/fieldOps.js',
  '/static/js/modules/health.js',
  '/static/js/modules/reproduction.js',
  '/static/js/modules/supplies.js',
  '/static/js/modules/rbac.js',
  '/static/js/modules/auth.js',
  '/static/js/modules/reports.js'
];

self.addEventListener('install', (e) => {
  e.waitUntil(
    caches.open(CACHE_NAME).then((cache) =>
      Promise.allSettled(STATIC_ASSETS.map((url) => cache.add(url)))
    )
  );
  self.skipWaiting();
});

self.addEventListener('activate', (e) => {
  e.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(
        keys.map((key) => {
          if (key !== CACHE_NAME) return caches.delete(key);
        })
      )
    )
  );
  self.clients.claim();
});

self.addEventListener('fetch', (e) => {
  if (e.request.method === 'GET') {
    const reqUrl = new URL(e.request.url);
    if (reqUrl.origin === self.location.origin &&
        (reqUrl.pathname.startsWith('/api/') || reqUrl.pathname.startsWith('/actuator/'))) {
      return;
    }
    e.respondWith(
      fetch(e.request)
        .then((res) => {
          if (res && res.status === 200 && e.request.url.startsWith(self.location.origin)) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(e.request, copy));
          }
          return res;
        })
        .catch(() => caches.match(e.request))
    );
  }
});

// Background Sync: notificar a las pestañas activas para vaciar la cola IndexedDB
self.addEventListener('sync', (e) => {
  if (e.tag === 'agrostock-outbox-sync') {
    e.waitUntil(
      self.clients.matchAll({ includeUncontrolled: true, type: 'window' }).then((clients) => {
        clients.forEach((client) => client.postMessage({ type: 'SYNC_OFFLINE_OUTBOX' }));
      })
    );
  }
});
