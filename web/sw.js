// Offline-first Service Worker for DGS ZME PTW Web PWA (Item 47)
const CACHE_VERSION = 'dgs-zme-ptw-v4';
const SHELL_CACHE = `${CACHE_VERSION}-shell`;
const DATA_CACHE = `${CACHE_VERSION}-data`;
const PHOTO_CACHE = `${CACHE_VERSION}-photos`;
const MAX_CACHED_PHOTOS = 180;

const SHELL_ASSETS = [
  './',
  './index.html',
  './styles.css',
  './manifest.webmanifest',
  './icons/app.svg',
  './i18n/ar.json',
  './i18n/en.json',
  './js/scene3d.js',
  './js/map2d.js',
  './js/main.js',
  './js/core/math.js',
  './js/core/validator.js',
  './js/core/i18n.js',
  './js/core/router.js',
  './js/core/gps.js',
  './js/core/diagnostics.js',
  './js/core/safetyEngine.js',
  './js/core/qrEncoder.js',
  './js/core/pdfReport.js',
  './js/core/security.js',
  './js/core/glbEngine.js',
  './js/store/db.js',
  './js/store/state.js',
  './js/ui/shell.js',
  './js/ui/lightbox.js',
  './js/ui/modals.js',
  './js/features/model3d.js',
  './js/features/mapGps.js',
  './js/features/guide.js',
  './js/features/equipment.js',
  './js/features/register.js',
  './js/features/audit.js',
  './js/features/checklists.js',
  './js/features/permits.js',
  './js/features/qrLabels.js',
  './js/features/security.js',
  './js/features/safety.js',
  './js/features/paga.js',
  './js/features/quiz.js'
];

self.addEventListener('install', event => {
  event.waitUntil(
    caches.open(SHELL_CACHE)
      .then(cache => cache.addAll(SHELL_ASSETS))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', event => {
  event.waitUntil(
    caches.keys().then(keys =>
      Promise.all(
        keys
          .filter(k => !k.startsWith(CACHE_VERSION))
          .map(k => caches.delete(k))
      )
    ).then(() => self.clients.claim())
  );
});

async function trimCache(cacheName, maxItems) {
  const cache = await caches.open(cacheName);
  const keys = await cache.keys();
  if (keys.length > maxItems) {
    const removeCount = keys.length - maxItems;
    await Promise.all(keys.slice(0, removeCount).map(k => cache.delete(k)));
  }
}

async function staleWhileRevalidate(request, cacheName) {
  const cache = await caches.open(cacheName);
  const cached = await cache.match(request);
  const networkPromise = fetch(request)
    .then(res => {
      if (res && res.ok) cache.put(request, res.clone());
      return res;
    })
    .catch(() => cached);
  return cached || networkPromise;
}

async function cacheFirstBounded(request, cacheName, maxItems) {
  const cache = await caches.open(cacheName);
  const cached = await cache.match(request);
  if (cached) return cached;
  const res = await fetch(request);
  if (res && res.ok) {
    await cache.put(request, res.clone());
    trimCache(cacheName, maxItems).catch(() => {});
  }
  return res;
}

self.addEventListener('fetch', event => {
  const req = event.request;
  if (req.method !== 'GET') return;

  const url = new URL(req.url);
  if (url.origin !== self.location.origin) return;

  // Navigation requests fall back to cached index.html for offline SPA routing
  if (req.mode === 'navigate') {
    event.respondWith(
      fetch(req)
        .then(res => {
          if (res && res.ok) {
            const copy = res.clone();
            caches.open(SHELL_CACHE).then(c => c.put('./index.html', copy));
          }
          return res;
        })
        .catch(() => caches.match('./index.html'))
    );
    return;
  }

  // Photos: cache-first with bounded LRU-style trimming
  if (url.pathname.includes('/assets/photos/')) {
    event.respondWith(cacheFirstBounded(req, PHOTO_CACHE, MAX_CACHED_PHOTOS));
    return;
  }

  // Shared plant datasets & map: stale-while-revalidate
  if (url.pathname.includes('/assets/plant_data.json') ||
      url.pathname.includes('/assets/photos.json') ||
      url.pathname.includes('/assets/plant_map.png')) {
    event.respondWith(staleWhileRevalidate(req, DATA_CACHE));
    return;
  }

  // App shell modules, CSS, i18n
  event.respondWith(staleWhileRevalidate(req, SHELL_CACHE));
});
