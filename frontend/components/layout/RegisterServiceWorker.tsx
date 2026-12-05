"use client";

import { useEffect } from "react";

/**
 * Registers public/sw.js (share target, Web Push). Needs HTTPS, except on localhost.
 * A push received while the site is open becomes a "notifications-changed" event, so the bell and lists refresh.
 */
export default function RegisterServiceWorker() {
  useEffect(() => {
    if (!("serviceWorker" in navigator)) return;
    navigator.serviceWorker.register("/sw.js", { scope: "/", updateViaCache: "none" }).catch(() => {});
    const onMessage = (e: MessageEvent) => {
      if (e.data?.type === "notification") window.dispatchEvent(new Event("notifications-changed"));
    };
    navigator.serviceWorker.addEventListener("message", onMessage);
    return () => navigator.serviceWorker.removeEventListener("message", onMessage);
  }, []);
  return null;
}
