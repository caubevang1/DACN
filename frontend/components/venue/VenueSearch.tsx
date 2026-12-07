"use client";

import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useEffect, useMemo, useState } from "react";
import SearchFilters from "@/components/filters/SearchFilters";
import LazyVenueMap, { type MapPoint } from "@/components/map/LazyVenueMap";
import VenueCard from "@/components/venue/VenueCard";
import { ApiError, apiRequest } from "@/lib/api/client";
import type { SearchIntent } from "@/lib/types/search";
import type { VenuePage, WardCount } from "@/lib/types/venue";
import { formatPriceRange } from "@/lib/venue/format";

const PAGE_SIZE = 50;

type Result = { key: string; data?: VenuePage; error?: string };

/** Search page: filters (in the URL), list and map. */
export default function VenueSearch() {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const query = searchParams.toString();
  const params = useMemo(() => new URLSearchParams(query), [query]);

  const [result, setResult] = useState<Result | null>(null);
  const [wards, setWards] = useState<WardCount[]>([]);
  const [hoveredId, setHoveredId] = useState<number | null>(null);
  const [view, setView] = useState<"list" | "map">("list");
  const [intent, setIntent] = useState<SearchIntent | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    apiRequest<WardCount[]>("/venues/wards", { signal: controller.signal })
      .then(setWards)
      .catch(() => {});
    return () => controller.abort();
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    const q = new URLSearchParams(query);
    if (!q.has("size")) q.set("size", String(PAGE_SIZE));
    apiRequest<VenuePage>(`/venues?${q}`, { signal: controller.signal })
      .then((data) => setResult({ key: query, data }))
      .catch((e: unknown) => {
        if (controller.signal.aborted) return;
        setResult({ key: query, error: e instanceof ApiError ? e.message : "Không tải được danh sách quán" });
      });
    return () => controller.abort();
  }, [query]);

  const loading = result?.key !== query;
  const page = result?.data;

  const points: MapPoint[] = useMemo(
    () =>
      (page?.items ?? [])
        .filter((v) => v.lat != null && v.lng != null)
        .map((v) => ({
          id: v.id,
          slug: v.slug,
          name: v.name,
          lat: v.lat!,
          lng: v.lng!,
          subtitle: formatPriceRange(v.priceFrom, v.priceTo) ?? v.ward,
        })),
    [page],
  );

  const center =
    params.has("lat") && params.has("lng")
      ? { lat: Number(params.get("lat")), lng: Number(params.get("lng")), radiusKm: Number(params.get("radiusKm") ?? 3) }
      : null;

  function apply(next: URLSearchParams) {
    const qs = next.toString();
    router.replace(qs ? `${pathname}?${qs}` : pathname, { scroll: false });
  }

  function goToPage(n: number) {
    const next = new URLSearchParams(params);
    if (n === 0) next.delete("page");
    else next.set("page", String(n));
    apply(next);
  }

  const totalPages = page ? Math.max(1, Math.ceil(page.total / page.size)) : 1;

  return (
    <div className="mx-auto grid w-full max-w-7xl flex-1 gap-6 px-4 py-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)] lg:px-6">
      <section className="flex min-w-0 flex-col gap-4">
        <SearchFilters key={query} params={params} wards={wards} onApply={apply} intent={intent} onIntent={setIntent} />

        <div className="flex items-center justify-between text-sm">
          <p aria-live="polite" className="text-zinc-600 dark:text-zinc-400">
            {loading ? "Đang tìm…" : page ? `${page.total} quán` : ""}
          </p>
          <div className="flex rounded-lg border border-zinc-300 p-0.5 lg:hidden dark:border-zinc-700" role="tablist">
            {(["list", "map"] as const).map((v) => (
              <button
                key={v}
                type="button"
                role="tab"
                aria-selected={view === v}
                onClick={() => setView(v)}
                className={`rounded-md px-3 py-1 ${view === v ? "bg-zinc-900 text-white dark:bg-zinc-100 dark:text-zinc-900" : ""}`}
              >
                {v === "list" ? "Danh sách" : "Bản đồ"}
              </button>
            ))}
          </div>
        </div>

        {result?.error && !loading && (
          <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700 dark:border-red-900 dark:bg-red-950 dark:text-red-300">
            {result.error}
          </p>
        )}

        <div className={view === "map" ? "hidden lg:block" : ""}>
          {page && page.items.length === 0 && !loading && (
            <p className="rounded-xl border border-dashed border-zinc-300 p-6 text-center text-sm text-zinc-500 dark:border-zinc-700">
              Không có quán nào khớp bộ lọc. Thử nới khoảng giá, bỏ khung giờ hoặc tăng bán kính.
            </p>
          )}
          <ul className={`flex flex-col gap-3 ${loading ? "opacity-60" : ""}`}>
            {page?.items.map((v) => (
              <VenueCard key={v.id} venue={v} selected={v.id === hoveredId} onHover={setHoveredId} />
            ))}
          </ul>
          {page && totalPages > 1 && (
            <nav className="mt-4 flex items-center justify-center gap-3 text-sm" aria-label="Phân trang">
              <button type="button" disabled={page.page === 0} onClick={() => goToPage(page.page - 1)} className="rounded-lg border border-zinc-300 px-3 py-1 disabled:opacity-40 dark:border-zinc-700">
                Trước
              </button>
              <span>
                Trang {page.page + 1}/{totalPages}
              </span>
              <button type="button" disabled={page.page + 1 >= totalPages} onClick={() => goToPage(page.page + 1)} className="rounded-lg border border-zinc-300 px-3 py-1 disabled:opacity-40 dark:border-zinc-700">
                Sau
              </button>
            </nav>
          )}
        </div>
      </section>

      <section
        className={`h-[70vh] overflow-hidden rounded-xl border border-zinc-200 lg:sticky lg:top-6 lg:block lg:h-[calc(100vh-7rem)] dark:border-zinc-800 ${
          view === "map" ? "" : "hidden"
        }`}
        aria-label="Bản đồ quán"
      >
        <LazyVenueMap points={points} center={center} selectedId={hoveredId} onSelect={setHoveredId} />
      </section>
    </div>
  );
}
