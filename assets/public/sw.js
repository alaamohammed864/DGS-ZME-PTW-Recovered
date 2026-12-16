/* Offline app shell and local photo cache. Bump CACHE_NAME when releasing new assets. */
importScripts('./offline-assets.js');

const CACHE_NAME = 'ptw-dgs-zme-offline-v2';
const APP_ROOT = self.registration.scope;
const CORE_ASSETS = [
  'index.html',
  'bilingual.js',
  'photos/photos.js',
  'photos/captions-en.js',
  'manifest.webmanifest',
  'offline-assets.js',
  'icons/app-192.png',
  'icons/app-512.png'
].map(path => new URL(path, APP_ROOT).href);
const PHOTO_ASSETS = (self.PTW_OFFLINE_ASSETS || []).map(path => new URL(path, APP_ROOT).href);

async function cacheInBatches(cache, urls, size) {
  for (let i = 0; i < urls.length; i += size) {
    await cache.addAll(urls.slice(i, i + size));
  }
}

self.addEventListener('install', event => {
  event.waitUntil((async () => {
    const cache = await caches.open(CACHE_NAME);
    await cache.addAll(CORE_ASSETS);
    await cacheInBatches(cache, PHOTO_ASSETS, 32);
    await self.skipWaiting();
  })());
});

self.addEventListener('activate', event => {
  event.waitUntil((async () => {
    const names = await caches.keys();
    await Promise.all(names.filter(name => name.startsWith('ptw-dgs-zme-offline-') && name !== CACHE_NAME).map(name => caches.delete(name)));
    await self.clients.claim();
  })());
});

self.addEventListener('fetch', event => {
  const request = event.request;
  if (request.method !== 'GET') return;
  const url = new URL(request.url);
  if (url.origin !== self.location.origin || !url.href.startsWith(APP_ROOT)) return;

  event.respondWith((async () => {
    const cache = await caches.open(CACHE_NAME);
    const cached = await cache.match(request);
    if (cached) return cached;
    try {
      const response = await fetch(request);
      if (response.ok && response.type === 'basic') await cache.put(request, response.clone());
      return response;
    } catch (error) {
      if (request.mode === 'navigate') {
        return (await cache.match(new URL('index.html', APP_ROOT).href)) || Response.error();
      }
      return Response.error();
    }
  })());
});
