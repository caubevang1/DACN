"use client";

import { BadgePercent, Clock, Heart, LocateFixed, Search, SlidersHorizontal, Users, Wallet, X } from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import { AiTag } from "@/components/common/AiTag";
import { Count } from "@/components/common/Count";
import { LazyVenueMap } from "@/components/map/lazy";
import type { CoveredArea, MapPoint } from "@/components/map/VenueMap";
import { useIsMobile } from "@/hooks/use-media-query";
import { apiRequest } from "@/lib/api/client";
import type { MapBounds } from "@/lib/map/config";
import {
  BOUNDS_KEYS,
  DEFAULT_RADIUS_KM,
  POINT_KEYS,
  activeFilterCount,
  hasBounds,
  hasPoint,
  without,
} from "@/lib/search/params";
import { currentTab, type SearchTab } from "@/lib/search/tabs";
import type { SearchIntent } from "@/lib/types/search";
import type { VenuePage, VenueSummary } from "@/lib/types/venue";
import { cn } from "@/lib/utils";
import { formatDistance, openState } from "@/lib/venue/format";
import FilterDialog, { type FilterSection } from "../FilterDialog";
import { RadiusSlider } from "../RadiusSlider";
import { SEARCH_PLACEHOLDER } from "../SearchPill";
import { useSentenceSearch } from "../useSentenceSearch";
import { useVenueSearch } from "../useVenueSearch";
import VenueQuickView from "./VenueQuickView";

const PAGE_SIZE = 200;
const NEARBY_DEALS = 3;

/** the map under the venue panel: keep in step with the panel (w-[436px]) and the sheet (max-h-[70%]) below */
const UNDER_PANEL: CoveredArea = { left: 436 };
const UNDER_SHEET: CoveredArea = { bottomShare: 0.7 };

type Picked = { venue: VenueSummary; tab?: "deals" };

/** "Bản đồ" tab: the map fills the page, search and filters float on it, a picked venue opens on the left. */
export default function MapSearch() {
  const search = useVenueSearch(PAGE_SIZE);
  const { params, page, apply } = search;
  const [intent, setIntent] = useState<SearchIntent | null>(null);
  const sentence = useSentenceSearch({ params, intent, onIntent: setIntent, onApply: apply, onNearMe: (base) => void search.nearMe(base) });
  const [filters, setFilters] = useState<{ open: boolean; section?: FilterSection }>({ open: false });
  const [picked, setPicked] = useState<Picked | null>(null);
  const [moved, setMoved] = useState<MapBounds | null>(null);
  const [located, setLocated] = useState<{ lat: string; lng: string } | null>(null);
  const deals = useNearbyDeals(located);

  const items = useMemo(() => page?.items ?? [], [page]);
  const points: MapPoint[] = useMemo(
    () =>
      items
        .filter((v) => v.lat != null && v.lng != null)
        .map((v) => ({
          id: v.id,
          lat: v.lat!,
          lng: v.lng!,
          label: v.name,
          closed: openState(v) === "CLOSED",
          deal: v.hasPromotion,
        })),
    [items],
  );
  const center = hasPoint(params)
    ? { lat: Number(params.get("lat")), lng: Number(params.get("lng")), radiusKm: Number(params.get("radiusKm") ?? DEFAULT_RADIUS_KM) }
    : null;
  const open = picked != null;
  const isMobile = useIsMobile();

  async function locate() {
    const pos = await search.nearMe();
    if (pos) setLocated(pos);
  }

  function searchHere() {
    if (!moved) return;
    const next = without(params, [...POINT_KEYS, ...BOUNDS_KEYS, "page"]);
    for (const key of BOUNDS_KEYS) next.set(key, String(moved[key]));
    if (next.get("sort") === "distance") next.delete("sort");
    setMoved(null);
    apply(next);
  }

  const tab = currentTab(params);
  // the tabs of the list, as chips: one at a time, pressing the active one goes back to all venues
  const toggleTab = (t: Exclude<SearchTab, "near" | "all">) => search.openTab(tab === t ? "all" : t);
  const people = params.get("people");
  const maxPrice = params.get("maxPrice");
  const chips: { key: string; label: string; icon: typeof Clock; on: boolean; onClick: () => void }[] = [
    { key: "open", label: "Đang mở", icon: Clock, on: tab === "open", onClick: () => toggleTab("open") },
    { key: "deal", label: "Có ưu đãi", icon: BadgePercent, on: tab === "deals", onClick: () => toggleTab("deals") },
    {
      key: "near",
      label: search.locating ? "Đang định vị…" : "Gần tôi",
      icon: LocateFixed,
      on: tab === "near",
      onClick: () => (tab === "near" ? search.openTab("all") : void locate()),
    },
    { key: "saved", label: "Yêu thích", icon: Heart, on: tab === "saved", onClick: () => toggleTab("saved") },
  ];
  if (people)
    chips.push({ key: "people", label: `${people} người`, icon: Users, on: true, onClick: () => setFilters({ open: true, section: "people" }) });
  if (maxPrice)
    chips.push({
      key: "price",
      label: `Dưới ${Math.round(Number(maxPrice) / 1000)}k`,
      icon: Wallet,
      on: true,
      onClick: () => setFilters({ open: true, section: "people" }),
    });
  const count = activeFilterCount(params);

  return (
    <div className="relative h-[calc(100dvh-4rem)] overflow-hidden md:h-[calc(100dvh-5rem)]">
      <LazyVenueMap
        points={points}
        center={center}
        activeId={picked?.venue.id ?? null}
        covered={isMobile ? UNDER_SHEET : UNDER_PANEL}
        onSelect={(id) => {
          const v = items.find((i) => i.id === id);
          if (v) setPicked({ venue: v });
        }}
        onBackgroundClick={() => setPicked(null)}
        fit={!hasBounds(params)}
        onUserMove={setMoved}
        controls="bottom-right"
        onLocate={() => void locate()}
        loading={search.loading}
        className={cn("isolate", open && "max-md:[&_[data-slot=map-controls]]:hidden")}
      />

      {/* search and filters float over the map; a picked venue has it to itself */}
      {!open && (
        <div className="pointer-events-none absolute inset-x-3 top-3 z-10 flex flex-col gap-2.5 md:inset-x-4 md:top-4 md:flex-row md:items-start md:gap-4">
          <div className="pointer-events-auto flex items-center gap-2 md:w-[404px] md:shrink-0">
            <form
              role="search"
              onSubmit={sentence.submit}
              className="flex h-12 min-w-0 flex-1 items-center gap-2.5 rounded-full bg-card pr-1.5 pl-4 shadow-[0_2px_6px_rgb(0_0_0/.15),0_6px_20px_rgb(0_0_0/.08)] md:h-[52px]"
            >
              <Search className="size-5 shrink-0" aria-hidden />
              <input
                value={sentence.text}
                onChange={(e) => sentence.setText(e.target.value)}
                maxLength={200}
                enterKeyHint="search"
                placeholder={SEARCH_PLACEHOLDER}
                aria-label="Tìm quán bằng câu tự nhiên"
                className="min-w-0 flex-1 bg-transparent text-sm outline-none placeholder:text-text-secondary md:text-[15px]"
              />
              {sentence.viaAi && <AiTag className="hidden shrink-0 md:inline-flex" />}
              <button
                type="submit"
                aria-label="Tìm"
                disabled={sentence.parsing}
                className="hidden size-10 shrink-0 cursor-pointer items-center justify-center rounded-full bg-primary text-primary-foreground hover:bg-primary/90 disabled:opacity-60 md:flex"
              >
                <Search className="size-[18px]" aria-hidden />
              </button>
            </form>
            <button
              type="button"
              onClick={() => setFilters({ open: true })}
              aria-label={count > 0 ? `Bộ lọc, ${count} đang bật` : "Bộ lọc"}
              className="relative flex size-12 shrink-0 cursor-pointer items-center justify-center rounded-full bg-card shadow-[0_2px_8px_rgb(0_0_0/.18)] md:hidden"
            >
              <SlidersHorizontal className="size-5" aria-hidden />
              <Count value={count} className="absolute -top-1 -right-1" />
            </button>
          </div>
          <div className="pointer-events-auto -mr-3 flex gap-2 overflow-x-auto pr-3 [scrollbar-width:none] md:mr-0 md:pt-1.5 md:pr-0">
            {chips.map((c) => (
              <MapChip key={c.key} on={c.on} onClick={c.onClick} disabled={c.key === "near" && search.locating}>
                <c.icon className="size-4" aria-hidden />
                {c.label}
              </MapChip>
            ))}
            {tab === "near" && (
              <RadiusSlider
                params={params}
                onApply={apply}
                className="h-[34px] shrink-0 rounded-full bg-card px-3.5 text-[13px] shadow-[0_2px_6px_rgb(0_0_0/.12)] md:h-10 md:px-4 md:text-sm"
              />
            )}
            <span className="hidden md:contents">
              <MapChip on={false} onClick={() => setFilters({ open: true })}>
                <SlidersHorizontal className="size-4" aria-hidden />
                Bộ lọc
                <Count value={count} />
              </MapChip>
            </span>
          </div>
        </div>
      )}

      {/* desktop: the picked venue on the left */}
      {picked && (
        <aside
          aria-label="Chi tiết quán"
          className="absolute inset-y-0 left-0 z-[5] hidden w-[436px] flex-col overflow-y-auto bg-card shadow-[4px_0_24px_rgb(0_0_0/.12)] md:flex"
        >
          <VenueQuickView
            key={picked.venue.id}
            venue={picked.venue}
            variant="panel"
            initialTab={picked.tab === "deals" ? "deals" : "overview"}
            onClose={() => setPicked(null)}
          />
        </aside>
      )}
      {/* mobile: a sheet over the map */}
      {picked && (
        <div
          aria-label="Chi tiết quán"
          role="dialog"
          className="absolute inset-x-0 bottom-0 z-30 max-h-[70%] overflow-y-auto rounded-t-sheet bg-card shadow-[0_-4px_24px_rgb(0_0_0/.15)] md:hidden"
        >
          <div className="mx-auto mt-2 h-1 w-9 rounded-full bg-zinc-300" aria-hidden />
          <VenueQuickView key={picked.venue.id} venue={picked.venue} variant="sheet" onClose={() => setPicked(null)} />
        </div>
      )}

      {moved && !open && (
        <button
          type="button"
          onClick={searchHere}
          className="absolute bottom-8 left-1/2 z-10 flex h-10 -translate-x-1/2 cursor-pointer items-center gap-2 rounded-full bg-card px-4 text-sm font-semibold shadow-[0_4px_16px_rgb(0_0_0/.18)] hover:bg-muted"
        >
          <Search className="size-4" aria-hidden />
          Tìm trong khu vực này
        </button>
      )}

      {deals.length > 0 && !open && (
        <section
          aria-label="Ưu đãi mới gần bạn"
          className="absolute bottom-24 left-3 z-10 w-[min(340px,calc(100%-24px))] rounded-card bg-card p-4 shadow-card md:bottom-8 md:left-4"
        >
          <div className="mb-2 flex items-center justify-between gap-2">
            <h2 className="flex items-center gap-2 text-sm font-semibold">
              <BadgePercent className="size-4 text-warning-foreground" aria-hidden />
              Ưu đãi mới gần bạn
            </h2>
            <button
              type="button"
              aria-label="Ẩn ưu đãi gần bạn"
              onClick={() => setLocated(null)}
              className="flex size-7 cursor-pointer items-center justify-center rounded-full hover:bg-muted"
            >
              <X className="size-4" aria-hidden />
            </button>
          </div>
          <ul className="flex flex-col">
            {deals.map((v) => (
              <li key={v.id}>
                <button
                  type="button"
                  onClick={() => setPicked({ venue: v, tab: "deals" })}
                  className="flex w-full cursor-pointer items-center justify-between gap-3 rounded-[8px] px-2 py-2 text-left text-sm hover:bg-muted"
                >
                  <span className="truncate font-medium">{v.name}</span>
                  <span className="shrink-0 text-text-secondary tabular-nums">{formatDistance(v.distanceM)}</span>
                </button>
              </li>
            ))}
          </ul>
        </section>
      )}

      <FilterDialog
        open={filters.open}
        section={filters.section}
        onOpenChange={(o) => setFilters((f) => ({ ...f, open: o }))}
        params={params}
        wards={search.wards}
        prices={items.flatMap((v) => (v.priceFrom != null ? [v.priceFrom] : []))}
        onApply={apply}
      />
    </div>
  );
}

function MapChip({ on, onClick, disabled, children }: { on: boolean; onClick: () => void; disabled?: boolean; children: React.ReactNode }) {
  return (
    <button
      type="button"
      aria-pressed={on}
      onClick={onClick}
      disabled={disabled}
      className={cn(
        "flex h-[34px] shrink-0 cursor-pointer items-center gap-2 rounded-full border bg-card px-3.5 text-[13px] whitespace-nowrap shadow-[0_2px_6px_rgb(0_0_0/.12)] md:h-10 md:px-4 md:text-sm",
        on ? "border-2 border-foreground bg-pill-selected px-[13px] font-semibold md:px-[15px]" : "border-card hover:border-foreground",
      )}
    >
      {children}
    </button>
  );
}

/** Venues with a promotion running near where the user just located themselves (nothing until they do). */
function useNearbyDeals(at: { lat: string; lng: string } | null): VenueSummary[] {
  const [result, setResult] = useState<{ key: string; items: VenueSummary[] } | null>(null);
  const key = at ? `${at.lat},${at.lng}` : null;
  useEffect(() => {
    if (!at) return;
    const controller = new AbortController();
    const q = new URLSearchParams({
      promotion: "true",
      lat: at.lat,
      lng: at.lng,
      radiusKm: String(DEFAULT_RADIUS_KM),
      sort: "distance",
      size: String(NEARBY_DEALS),
    });
    apiRequest<VenuePage>(`/venues?${q}`, { signal: controller.signal })
      .then((p) => setResult({ key: `${at.lat},${at.lng}`, items: p.items }))
      .catch(() => {});
    return () => controller.abort();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);
  return key && result?.key === key ? result.items : [];
}
