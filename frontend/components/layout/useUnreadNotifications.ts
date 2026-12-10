"use client";

import { useEffect, useState } from "react";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { NotificationPage } from "@/lib/types/owner";

/** Unread notification count; refreshed every minute, on focus and when the list changes. */
export function useUnreadNotifications(enabled: boolean): number {
  const { authRequest } = useAuth();
  const [unread, setUnread] = useState(0);

  useEffect(() => {
    if (!enabled) return;
    let cancelled = false;
    const load = () =>
      authRequest<NotificationPage>("/me/notifications?limit=1")
        .then((p) => !cancelled && setUnread(p.unread))
        .catch(() => {});
    void load();
    const timer = setInterval(load, 60_000);
    const onChange = () => void load();
    window.addEventListener("focus", onChange);
    window.addEventListener("notifications-changed", onChange);
    return () => {
      cancelled = true;
      clearInterval(timer);
      window.removeEventListener("focus", onChange);
      window.removeEventListener("notifications-changed", onChange);
    };
  }, [authRequest, enabled]);

  return enabled ? unread : 0;
}
