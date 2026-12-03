// Service worker: only handles Web Share Target posts. No offline caching.
const SHARE_CACHE = "share-target";

self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", (event) => event.waitUntil(self.clients.claim()));

self.addEventListener("fetch", (event) => {
  const url = new URL(event.request.url);
  if (event.request.method === "POST" && url.pathname === "/share-target") {
    event.respondWith(handleShare(event.request));
  }
});

async function handleShare(request) {
  const form = await request.formData();
  const cache = await caches.open(SHARE_CACHE);
  const text = [form.get("title"), form.get("text")].filter((v) => typeof v === "string" && v.trim()).join("\n");
  await cache.put("/shared/meta", new Response(JSON.stringify({ text, url: form.get("url") || "" }), { headers: { "Content-Type": "application/json" } }));
  const file = form.get("file");
  if (file && typeof file !== "string" && file.size > 0) {
    await cache.put("/shared/file", new Response(file, { headers: { "Content-Type": file.type, "X-File-Name": encodeURIComponent(file.name || "anh.jpg") } }));
  } else {
    await cache.delete("/shared/file");
  }
  return Response.redirect("/owner/share", 303);
}
