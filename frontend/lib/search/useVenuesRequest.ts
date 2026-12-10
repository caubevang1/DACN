"use client";

import { useCallback } from "react";
import { apiRequest } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { VenuePage } from "@/lib/types/venue";
import { onlySaved } from "./params";

/**
 * Loads venues for a search. The "Yêu thích" tab searches the user's own saved venues, a signed-in API with the
 * same filters; everything else is the public search.
 */
export function useVenuesRequest() {
  const { authRequest } = useAuth();
  return useCallback(
    (params: URLSearchParams, signal: AbortSignal): Promise<VenuePage> => {
      if (!onlySaved(params)) return apiRequest<VenuePage>(`/venues?${params}`, { signal });
      const q = new URLSearchParams(params);
      q.delete("saved");
      return authRequest<VenuePage>(`/me/saved?${q}`, { signal });
    },
    [authRequest],
  );
}
