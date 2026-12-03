"use client";

import { useEffect } from "react";

/** Registers public/sw.js (share target only). Needs HTTPS, except on localhost. */
export default function RegisterServiceWorker() {
  useEffect(() => {
    if (!("serviceWorker" in navigator)) return;
    navigator.serviceWorker.register("/sw.js", { scope: "/", updateViaCache: "none" }).catch(() => {});
  }, []);
  return null;
}
