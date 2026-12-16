"use client";

import { Loader2, Search, SlidersHorizontal } from "lucide-react";
import { AiTag } from "@/components/common/AiTag";
import { Count } from "@/components/common/Count";
import { Button } from "@/components/ui/button";
import { activeFilterCount } from "@/lib/search/params";
import type { useSentenceSearch } from "./useSentenceSearch";

type Sentence = { sentence: ReturnType<typeof useSentenceSearch> };

/** Placeholder of every venue search field (home, mobile, map). */
export const SEARCH_PLACEHOLDER = "Nhập tên, địa chỉ…";

/** The home search: a venue name or a sentence the AI reads. Filters have their own button. */
export function SearchPill({ sentence }: Sentence) {
  const { text, setText, submit, parsing } = sentence;
  return (
    <form
      role="search"
      onSubmit={submit}
      className="flex h-[68px] w-full max-w-[720px] items-center rounded-full border border-border bg-card py-1.5 pr-1.5 pl-2 shadow-search"
    >
      <label className="flex h-full min-w-0 flex-1 cursor-text flex-col justify-center gap-0.5 rounded-full px-5 hover:bg-muted">
        <b className="flex items-center gap-1.5 text-xs font-semibold">
          Tìm quán <AiTag className="py-px" />
        </b>
        <input
          value={text}
          onChange={(e) => setText(e.target.value)}
          maxLength={200}
          enterKeyHint="search"
          placeholder={SEARCH_PLACEHOLDER}
          aria-label="Tìm bằng câu tự nhiên"
          className="min-w-0 bg-transparent text-sm outline-none placeholder:text-text-secondary"
        />
      </label>
      <Button type="submit" className="h-[54px] shrink-0 gap-2 rounded-full px-[22px] text-[15px]" disabled={parsing}>
        {parsing ? <Loader2 className="animate-spin" aria-hidden /> : <Search aria-hidden />}
        {parsing ? "Đang hiểu…" : "Tìm"}
      </Button>
    </form>
  );
}

type MobileProps = Sentence & { params: URLSearchParams; onOpenFilters: () => void };

/** Mobile: the sentence in a rounded field, and a round filter button. */
export function SearchPillMobile({ params, sentence, onOpenFilters }: MobileProps) {
  const count = activeFilterCount(params);
  const { text, setText, submit, parsing } = sentence;
  return (
    <div className="flex items-center gap-2.5">
      <form
        role="search"
        onSubmit={submit}
        className="flex h-14 min-w-0 flex-1 items-center gap-3 rounded-full border border-border bg-card px-4 shadow-[0_3px_12px_rgb(0_0_0/0.08)]"
      >
        {parsing ? <Loader2 className="size-5 shrink-0 animate-spin" aria-hidden /> : <Search className="size-5 shrink-0" aria-hidden />}
        <input
          value={text}
          onChange={(e) => setText(e.target.value)}
          maxLength={200}
          enterKeyHint="search"
          placeholder={SEARCH_PLACEHOLDER}
          aria-label="Tìm quán bằng tên hoặc câu tự nhiên"
          className="h-full min-w-0 flex-1 bg-transparent text-sm font-semibold outline-none placeholder:font-semibold placeholder:text-foreground"
        />
      </form>
      <Button
        type="button"
        variant="outline"
        size="icon"
        className="relative size-11 shrink-0 rounded-full"
        aria-label={count > 0 ? `Bộ lọc, ${count} đang bật` : "Bộ lọc"}
        onClick={onOpenFilters}
      >
        <SlidersHorizontal aria-hidden />
        <Count value={count} className="absolute -top-1 -right-1" />
      </Button>
    </div>
  );
}
