"use client";

import { ChevronLeft, ChevronRight, SlidersHorizontal } from "lucide-react";
import { useState } from "react";
import { Count } from "@/components/common/Count";
import { Button } from "@/components/ui/button";
import { Select, SelectContent, SelectItem, SelectTrigger } from "@/components/ui/select";
import { NoSavedVenues } from "@/components/venue/SavedVenues";
import VenueTile, { VenueTileSkeleton } from "@/components/venue/VenueTile";
import { SORT_LABEL, activeFilterCount, filterChips, hasPoint, onlySaved, resultPhrase, without, type Sort } from "@/lib/search/params";
import type { SearchIntent } from "@/lib/types/search";
import { cn } from "@/lib/utils";
import FilterDialog from "./FilterDialog";
import NoResults, { LoadError } from "./NoResults";
import { RadiusSlider } from "./RadiusSlider";
import { SearchPill, SearchPillMobile } from "./SearchPill";
import { SearchTabs } from "./SearchTabs";
import { useSentenceSearch } from "./useSentenceSearch";
import { useVenueSearch } from "./useVenueSearch";

const PAGE_SIZE = 48;
const RELEVANCE = "relevance";

/** Home, "Danh sách" tab: sentence search, tabs, filters, a grid of venues. The map tab is /map. */
export default function HomeSearch() {
  const search = useVenueSearch(PAGE_SIZE);
  const { params, page, loading, error, apply } = search;
  const [intent, setIntent] = useState<SearchIntent | null>(null);
  const [filtersOpen, setFiltersOpen] = useState(false);
  const sentence = useSentenceSearch({ params, intent, onIntent: setIntent, onApply: apply, onNearMe: (base) => void search.nearMe(base) });
  const sort = (params.get("sort") ?? "") as Sort;
  // the "Yêu thích" tab with nothing narrowing it down
  const allSaved = onlySaved(params) && !params.has("q") && filterChips(params).length === 1;
  const filterCount = activeFilterCount(params);
  const totalPages = page ? Math.max(1, Math.ceil(page.total / page.size)) : 1;

  function goToPage(n: number) {
    const next = new URLSearchParams(params);
    if (n === 0) next.delete("page");
    else next.set("page", String(n));
    apply(next);
    window.scrollTo({ top: 0 });
  }

  function setSort(value: string) {
    const next = without(params, ["sort"]);
    if (value !== RELEVANCE) next.set("sort", value);
    apply(next);
  }

  return (
    <div className="flex flex-1 flex-col">
      {/* mobile: the page's own top bar */}
      <div className="sticky top-0 z-30 flex flex-col gap-2.5 bg-card px-4 pt-3.5 shadow-[0_1px_0_var(--color-divider)] md:hidden">
        <SearchPillMobile params={params} sentence={sentence} onOpenFilters={() => setFiltersOpen(true)} />
        <SearchTabs params={params} onOpen={search.openTab} locating={search.locating} compact />
      </div>

      <section className="hidden flex-col items-center gap-5 px-8 pt-6 pb-2 md:flex">
        <h1 className="text-center text-[28px] leading-[34px] font-semibold tracking-[-.01em]">Tìm music box ở Hà Nội</h1>
        <SearchPill sentence={sentence} />
      </section>
      <div className="hidden md:block">
        <SearchTabs params={params} onOpen={search.openTab} locating={search.locating} />
      </div>

      <div className="flex flex-col gap-5 px-5 pt-5 pb-10 md:px-12 md:pt-6 md:pb-28">
        <div className="flex flex-wrap items-center gap-x-4 gap-y-3">
          <p className="mr-auto text-sm" aria-live="polite">
            {loading && !page ? (
              "Đang tìm…"
            ) : page ? (
              <>
                <b className="font-semibold tabular-nums">{page.total}</b> {resultPhrase(params)}
              </>
            ) : null}
          </p>
          {hasPoint(params) && <RadiusSlider params={params} onApply={apply} />}
          <Button
            variant="outline"
            size="sm"
            className="hidden md:inline-flex"
            onClick={() => setFiltersOpen(true)}
            aria-label={filterCount > 0 ? `Bộ lọc, ${filterCount} đang bật` : "Bộ lọc"}
          >
            <SlidersHorizontal aria-hidden />
            Bộ lọc
            <Count value={filterCount} />
          </Button>
          <Select value={sort || RELEVANCE} onValueChange={setSort}>
            <SelectTrigger size="sm" className="hidden w-auto gap-2 md:flex" aria-label="Sắp xếp">
              <span className="text-muted-foreground">Sắp xếp:</span>
              <b className="font-medium">{SORT_LABEL[sort] ?? SORT_LABEL[""]}</b>
            </SelectTrigger>
            {/* popper: the default placement aligns with a SelectValue, which this trigger does not have */}
            <SelectContent position="popper" align="end">
              {(["", "distance", "price", "name"] as Sort[])
                .filter((s) => s !== "distance" || hasPoint(params))
                .map((s) => (
                  <SelectItem key={s || RELEVANCE} value={s || RELEVANCE}>
                    {SORT_LABEL[s]}
                  </SelectItem>
                ))}
            </SelectContent>
          </Select>
        </div>

        {error ? (
          <LoadError message={error} onRetry={search.retry} />
        ) : !page && loading ? (
          <div
            className="grid grid-cols-1 gap-x-6 gap-y-8 sm:grid-cols-[repeat(auto-fill,minmax(260px,1fr))]"
            role="status"
            aria-label="Đang tải danh sách quán"
          >
            {Array.from({ length: 8 }, (_, i) => (
              <VenueTileSkeleton key={i} />
            ))}
          </div>
        ) : page && page.items.length === 0 && allSaved && !loading ? (
          <NoSavedVenues>
            <Button variant="tool" size="lg" onClick={() => search.openTab("all")}>
              Xem tất cả quán
            </Button>
          </NoSavedVenues>
        ) : page && page.items.length === 0 ? (
          <NoResults params={params} onApply={apply} />
        ) : page ? (
          <ul
            className={cn(
              "grid grid-cols-1 gap-x-6 gap-y-7 transition-opacity sm:grid-cols-[repeat(auto-fill,minmax(260px,1fr))] md:gap-y-8",
              loading && "opacity-60",
            )}
          >
            {page.items.map((v) => (
              <li key={v.id}>
                <VenueTile venue={v} />
              </li>
            ))}
          </ul>
        ) : null}

        {page && totalPages > 1 && (
          <nav className="flex items-center justify-center gap-2 pt-4" aria-label="Phân trang">
            <Button variant="outline" size="sm" disabled={page.page === 0} onClick={() => goToPage(page.page - 1)}>
              <ChevronLeft aria-hidden />
              Trước
            </Button>
            <span className="px-3 text-sm tabular-nums">
              Trang <b>{page.page + 1}</b>/{totalPages}
            </span>
            <Button variant="outline" size="sm" disabled={page.page + 1 >= totalPages} onClick={() => goToPage(page.page + 1)}>
              Sau
              <ChevronRight aria-hidden />
            </Button>
          </nav>
        )}
      </div>

      <FilterDialog
        open={filtersOpen}
        onOpenChange={setFiltersOpen}
        params={params}
        wards={search.wards}
        prices={(page?.items ?? []).flatMap((v) => (v.priceFrom != null ? [v.priceFrom] : []))}
        onApply={apply}
      />
    </div>
  );
}
