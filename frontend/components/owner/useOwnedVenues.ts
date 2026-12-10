"use client";

import { useEffect, useState } from "react";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { OwnedVenue } from "@/lib/types/owner";

/** Event fired after the owner changes something the venue counters show (bookings, confirmations). */
export const OWNER_VENUES_CHANGED = "owner-venues-changed";

/** The signed-in owner's venues with today's counters; null while loading, [] on error. */
export function useOwnedVenues(): OwnedVenue[] | null {
  const { authRequest } = useAuth();
  const [venues, setVenues] = useState<OwnedVenue[] | null>(null);

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<OwnedVenue[]>("/owner/venues")
        .then((v) => !cancelled && setVenues(v))
        .catch(() => !cancelled && setVenues((v) => v ?? []));
    void load();
    window.addEventListener(OWNER_VENUES_CHANGED, load);
    window.addEventListener("focus", load);
    return () => {
      cancelled = true;
      window.removeEventListener(OWNER_VENUES_CHANGED, load);
      window.removeEventListener("focus", load);
    };
  }, [authRequest]);

  return venues;
}
