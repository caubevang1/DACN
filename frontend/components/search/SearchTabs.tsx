"use client";

import { BadgePercent, Clock, Heart, LayoutGrid, LocateFixed, type LucideIcon } from "lucide-react";
import { currentTab, type SearchTab } from "@/lib/search/tabs";
import { cn } from "@/lib/utils";

type Props = {
  params: URLSearchParams;
  onOpen: (tab: SearchTab) => void;
  locating: boolean;
  /** mobile: smaller row */
  compact?: boolean;
};

const TABS: { key: SearchTab; label: string; icon: LucideIcon }[] = [
  { key: "all", label: "Tất cả", icon: LayoutGrid },
  { key: "near", label: "Gần tôi", icon: LocateFixed },
  { key: "open", label: "Đang mở", icon: Clock },
  { key: "deals", label: "Có ưu đãi", icon: BadgePercent },
  { key: "saved", label: "Yêu thích", icon: Heart },
];

/** Tabs under the search, equal widths across the page, one at a time. Switching keeps the filters. */
export function SearchTabs({ params, onOpen, locating, compact }: Props) {
  const current = currentTab(params);

  return (
    <nav
      aria-label="Nhóm quán"
      className={cn("grid grid-cols-5", !compact && "border-b border-border px-12 pt-2")}
    >
      {TABS.map(({ key, label, icon: Icon }) => (
        <button
          key={key}
          type="button"
          aria-current={key === current ? "true" : undefined}
          onClick={() => key !== current && onOpen(key)}
          disabled={key === "near" && locating}
          className={cn(
            "flex cursor-pointer flex-col items-center gap-2 border-b-2 px-1 pt-2.5 pb-3 text-xs font-medium whitespace-nowrap transition-colors focus-visible:ring-2 focus-visible:ring-foreground focus-visible:outline-none",
            compact && "pt-1 pb-2",
            key === current
              ? "border-foreground text-foreground"
              : "border-transparent text-muted-foreground hover:border-border hover:text-foreground",
          )}
        >
          <Icon className="size-6 stroke-[1.6]" aria-hidden />
          {key === "near" && locating ? "Định vị…" : label}
        </button>
      ))}
    </nav>
  );
}
