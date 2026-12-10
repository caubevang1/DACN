"use client";

import { useEffect, useState } from "react";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { AdminSummary } from "@/lib/types/admin";

/** Event fired after an admin action that changes a sidebar counter (review, retry, claim decision). */
export const ADMIN_SUMMARY_CHANGED = "admin-summary-changed";

/** Counters for the admin sidebar; refreshed on focus, every minute and after admin actions. */
export function useAdminSummary(enabled: boolean): AdminSummary | null {
  const { authRequest } = useAuth();
  const [summary, setSummary] = useState<AdminSummary | null>(null);

  useEffect(() => {
    if (!enabled) return;
    let cancelled = false;
    const load = () =>
      authRequest<AdminSummary>("/admin/summary")
        .then((s) => !cancelled && setSummary(s))
        .catch(() => {});
    void load();
    const timer = setInterval(load, 60_000);
    window.addEventListener(ADMIN_SUMMARY_CHANGED, load);
    window.addEventListener("focus", load);
    return () => {
      cancelled = true;
      clearInterval(timer);
      window.removeEventListener(ADMIN_SUMMARY_CHANGED, load);
      window.removeEventListener("focus", load);
    };
  }, [authRequest, enabled]);

  return summary;
}

/** Tells the sidebar to reload its counters. */
export function adminSummaryChanged() {
  window.dispatchEvent(new Event(ADMIN_SUMMARY_CHANGED));
}
