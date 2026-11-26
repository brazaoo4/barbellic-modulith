const cacheName = "barbellic-static-v1";
const offlinePath = "/offline";

self.addEventListener("install", (event) => {
  event.waitUntil((async () => {
    const cache = await caches.open(cacheName);
    const page = await fetch(offlinePath, { cache: "reload", credentials: "omit" });
    if (!page.ok) throw new Error("Offline page unavailable");
    const html = await page.clone().text();
    const chunks = Array.from(html.matchAll(/(?:src|href)="(\/_next\/static\/[^"]+)"/g), (match) => match[1]);
    await cache.addAll([...new Set([...chunks, "/icons/icon-192.png", "/icons/icon-512.png"])]);
    await cache.put(offlinePath, page);
    await self.skipWaiting();
  })());
});

self.addEventListener("activate", (event) => {
  event.waitUntil((async () => {
    const names = await caches.keys();
    await Promise.all(names.filter((name) => name.startsWith("barbellic-static-") && name !== cacheName).map((name) => caches.delete(name)));
    await self.clients.claim();
  })());
});

self.addEventListener("fetch", (event) => {
  const { request } = event;
  const url = new URL(request.url);
  if (request.method !== "GET" || url.origin !== self.location.origin || url.pathname.startsWith("/api/")) return;
  if (request.mode === "navigate" && request.headers.get("accept")?.includes("text/html")) {
    event.respondWith(fetch(request).catch(() => caches.open(cacheName).then((cache) => cache.match(offlinePath))));
  } else if (url.pathname.startsWith("/_next/static/") || url.pathname.startsWith("/icons/")) {
    event.respondWith((async () => {
      const cache = await caches.open(cacheName);
      const existing = await cache.match(request);
      if (existing) return existing;
      const response = await fetch(request);
      if (response.ok) await cache.put(request, response.clone());
      return response;
    })());
  }
});
