"use client";

import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { toast } from "sonner";
import { useGeolocation } from "@/hooks/use-geolocation";
import { ApiError, apiRequest } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { useSavedIds } from "@/lib/saved/SavedVenues";
import { BOUNDS_KEYS, DEFAULT_RADIUS_KM, onlySaved, without } from "@/lib/search/params";
import { withTab, type SearchTab } from "@/lib/search/tabs";
import { useVenuesRequest } from "@/lib/search/useVenuesRequest";
import type { VenuePage, WardCount } from "@/lib/types/venue";

type Result = { key: string; data?: VenuePage; error?: string };

/**
 * The search behind the home grid and the map: filters live in the URL, results follow it. Shared so that both
 * tabs read the same query and switching tabs keeps the search.
 */
export function useVenueSearch(pageSize: number) {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const query = searchParams.toString();
  const params = useMemo(() => new URLSearchParams(query), [query]);
  const [result, setResult] = useState<Result | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [wards, setWards] = useState<WardCount[]>([]);
  const geo = useGeolocation();
  const { status } = useAuth();
  const request = useVenuesRequest();
  const savedIds = useSavedIds();
  const saved = onlySaved(params);
  const waitForLogin = saved && status !== "authenticated";

  useEffect(() => {
    const controller = new AbortController();
    apiRequest<WardCount[]>("/venues/wards", { signal: controller.signal })
      .then(setWards)
      .catch(() => {});
    return () => controller.abort();
  }, []);

  useEffect(() => {
    if (waitForLogin) return;
    const controller = new AbortController();
    const q = new URLSearchParams(query);
    if (!q.has("size")) q.set("size", String(pageSize));
    request(q, controller.signal)
      .then((data) => setResult({ key: query, data }))
      .catch((e: unknown) => {
        if (controller.signal.aborted) return;
        setResult({
          key: query,
          error:
            e instanceof ApiError && e.status < 500 ? e.message : "Máy chủ đang bận hoặc mạng của bạn không ổn định. Bộ lọc vẫn được giữ nguyên.",
        });
      });
    return () => controller.abort();
  }, [query, attempt, pageSize, request, waitForLogin]);

  const apply = useCallback(
    (next: URLSearchParams) => {
      const qs = next.toString();
      router.replace(qs ? `${pathname}?${qs}` : pathname, { scroll: false });
    },
    [router, pathname],
  );

  // signed out (or a shared link): nobody's saved venues to show, so back to all of them
  useEffect(() => {
    if (saved && status === "anonymous") apply(withTab(params, "all"));
  }, [saved, status, params, apply]);

  /** Locates the user, then searches around them: the "near" tab of this search, or on top of `base` (a parsed sentence). */
  const nearMe = useCallback(
    async (base?: URLSearchParams) => {
      const pos = await geo.locate();
      if (!pos) {
        toast.error("Không lấy được vị trí. Hãy cho phép truy cập vị trí rồi thử lại.");
        if (base) apply(without(base, []));
        return null;
      }
      const next = without(base ?? withTab(params, "all"), BOUNDS_KEYS);
      next.set("lat", pos.lat);
      next.set("lng", pos.lng);
      next.set("radiusKm", params.get("radiusKm") ?? String(DEFAULT_RADIUS_KM));
      apply(next);
      return pos;
    },
    [geo, params, apply],
  );

  /** Opens a tab with the filters kept; "near" asks for the position and "saved" for a login first. */
  function openTab(tab: SearchTab) {
    if (tab === "near") return void nearMe();
    const next = withTab(params, tab);
    if (tab === "saved" && status === "anonymous") router.push(`/login?next=${encodeURIComponent(`${pathname}?${next}`)}`);
    else apply(next);
  }

  // a venue unsaved on the "saved" tab leaves the list at once
  const data = result?.data;
  const page = useMemo(() => {
    if (!data || !saved || !savedIds || result?.key !== query) return data;
    const items = data.items.filter((v) => savedIds.has(v.id));
    return { ...data, items, total: data.total - (data.items.length - items.length) };
  }, [data, saved, savedIds, result?.key, query]);

  const loading = result?.key !== query;
  return {
    params,
    page,
    loading,
    error: loading ? undefined : result?.error,
    retry: () => setAttempt((n) => n + 1),
    wards,
    apply,
    openTab,
    nearMe,
    locating: geo.locating,
  };
}
