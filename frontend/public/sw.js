// Service worker: Web Share Target posts and Web Push notifications. No offline caching.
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

// Web Push: payload {title, body, link, tag} from the worker's push channel
self.addEventListener("push", (event) => {
  let data = {};
  try {
    data = event.data ? event.data.json() : {};
  } catch {
    data = { body: event.data ? event.data.text() : "" };
  }
  event.waitUntil(
    Promise.all([
      self.registration.showNotification(data.title || "Music Box Hà Nội", {
        body: data.body || "",
        tag: data.tag,
        icon: "/pwa/icon-192",
        badge: "/pwa/icon-192",
        data: { link: data.link || "/notifications" },
      }),
      // open tabs refresh their bell and lists
      self.clients
        .matchAll({ type: "window", includeUncontrolled: true })
        .then((tabs) => tabs.forEach((tab) => tab.postMessage({ type: "notification" }))),
    ]),
  );
});

self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  const target = new URL(event.notification.data?.link || "/notifications", self.location.origin).href;
  event.waitUntil(
    self.clients.matchAll({ type: "window", includeUncontrolled: true }).then((tabs) => {
      const same = tabs.find((t) => t.url === target);
      if (same) return same.focus();
      const any = tabs.find((t) => new URL(t.url).origin === self.location.origin);
      if (any) return any.focus().then((t) => t.navigate(target));
      return self.clients.openWindow(target);
    }),
  );
});
