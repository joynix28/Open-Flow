// Open Flow s'ouvre sans réseau. La page du jour passe d'abord ; la copie sert de secours.
const NAME = "open-flow-app-4.1.1";
const FILES = ["./", "app.js", "bridge.js", "i18n.js", "icon-180.png", "icon-192.png", "icon-512.png", "icon-mask.png", "icon.svg", "icons.svg", "liquid.js", "manifest.webmanifest", "shade.js", "styles.css"];
addEventListener("install", (e) => e.waitUntil(caches.open(NAME).then((c) => c.addAll(FILES)).then(() => skipWaiting())));
addEventListener("activate", (e) => e.waitUntil(caches.keys().then((all) => Promise.all(all.filter((k) => k !== NAME).map((k) => caches.delete(k)))).then(() => clients.claim())));
addEventListener("fetch", (e) => {
  if (e.request.method !== "GET" || new URL(e.request.url).origin !== location.origin) return;
  e.respondWith(fetch(e.request).then((a) => { const copy = a.clone(); if (a.ok) caches.open(NAME).then((c) => c.put(e.request, copy)); return a; }).catch(() => caches.match(e.request, { ignoreSearch: true })));
});
