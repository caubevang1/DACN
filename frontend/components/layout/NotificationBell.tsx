"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { NotificationPage } from "@/lib/types/owner";

/** Unread count in the header; refreshed every minute and when the tab regains focus. */
export default function NotificationBell() {
  const { authRequest } = useAuth();
  const [unread, setUnread] = useState(0);

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<NotificationPage>("/me/notifications?limit=1")
        .then((p) => !cancelled && setUnread(p.unread))
        .catch(() => {});
    void load();
    const timer = setInterval(load, 60_000);
    const onFocus = () => void load();
    window.addEventListener("focus", onFocus);
    window.addEventListener("notifications-changed", onFocus);
    return () => {
      cancelled = true;
      clearInterval(timer);
      window.removeEventListener("focus", onFocus);
      window.removeEventListener("notifications-changed", onFocus);
    };
  }, [authRequest]);

  return (
    <Link href="/notifications" className="relative hover:underline" aria-label={unread > 0 ? `Thông báo, ${unread} chưa đọc` : "Thông báo"}>
      Thông báo
      {unread > 0 && (
        <span className="absolute -top-2 -right-4 min-w-5 rounded-full bg-red-600 px-1 text-center text-xs font-semibold text-white">{unread > 99 ? "99+" : unread}</span>
      )}
    </Link>
  );
}
