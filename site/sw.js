// La dictée en ligne habitait ici avant d'aller dans app/. Cette copie efface l'ancienne et laisse la place au site.
self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", (e) => e.waitUntil((async () => { for (const k of await caches.keys()) if (!k.includes("app")) await caches.delete(k); await self.registration.unregister(); for (const c of await self.clients.matchAll({ type: "window" })) { await fetch(c.url, { cache: "reload" }).catch(() => {}); c.navigate(c.url); } })()));
