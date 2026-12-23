const CACHE_NAME = "socialindia-pwa-v13-0";
const SHELL_ASSETS = [
  "./",
  "./index.html",
  "./manifest.webmanifest",
  "./styles/app.css",
  "./js/main.js",
  "./js/api.js",
  "./js/api-ext.js",
  "./js/firebase-config.js",
  "./js/media.js",
  "./js/filters.js",
  "./js/apk-modal.js",
  "./js/create-modal.js",
  "./js/icons.js",
  "./js/state.js",
  "./js/effects.js",
  "./js/splash.js",
  "./js/nav.js",
  "./js/sheets.js",
  "./js/screens/home.js",
  "./js/screens/reels.js",
  "./js/screens/discover.js",
  "./js/screens/messages.js",
  "./js/screens/profile.js",
  "./js/screens/wallet.js",
  "./assets/logo.svg",
  "./assets/icon-classic.svg"
];

self.addEventListener("install", (event) => {
  self.skipWaiting();
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => cache.addAll(SHELL_ASSETS).catch(() => {}))
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
    ).then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const req = event.request;
  if (req.method !== "GET") return;
  const url = new URL(req.url);
  if (url.origin !== self.location.origin) return;

  // Network-first for HTML/JS/CSS so users always get latest bug fixes immediately; fallback to cache offline
  if (req.mode === "navigate" || /\.(html|js|css|webmanifest)$/.test(url.pathname)) {
    event.respondWith(
      fetch(req)
        .then((resp) => {
          if (resp && resp.ok) {
            const clone = resp.clone();
            caches.open(CACHE_NAME).then((c) => c.put(req, clone)).catch(() => {});
          }
          return resp;
        })
        .catch(() => caches.match(req).then((c) => c || (req.mode === "navigate" ? caches.match("./index.html") : undefined)))
    );
    return;
  }

  // Static images/icons/SVGs -> stale-while-revalidate for instant 60fps mobile shell start
  event.respondWith(
    caches.match(req).then((cached) => {
      const netFetch = fetch(req)
        .then((resp) => {
          if (resp && resp.ok) {
            const clone = resp.clone();
            caches.open(CACHE_NAME).then((c) => c.put(req, clone)).catch(() => {});
          }
          return resp;
        })
        .catch(() => cached);
      return cached || netFetch;
    })
  );
});
