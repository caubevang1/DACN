import Link from "next/link";
import { Count } from "@/components/common/Count";
import { cn } from "@/lib/utils";

export type PillNavItem = {
  href: string;
  label: string;
  active: boolean;
  count?: number;
  /** muted grey count, or a class for a coloured one (danger, warning) */
  countMuted?: boolean;
  countClass?: string;
};

/** Owner and admin navigation: rounded pills; a scrolling row when `scroll` (below md). */
export function PillNav({ items, label, scroll }: { items: PillNavItem[]; label: string; scroll?: boolean }) {
  return (
    <nav aria-label={label} className={cn("flex items-center gap-1", scroll && "overflow-x-auto px-3 py-2 [scrollbar-width:none]")}>
      {items.map((item) => (
        <Link
          key={item.label}
          href={item.href}
          aria-current={item.active ? "page" : undefined}
          className={cn(
            "inline-flex h-10 shrink-0 items-center gap-2 rounded-full px-4 text-sm font-medium whitespace-nowrap text-text-secondary hover:bg-pill-selected hover:text-foreground",
            item.active && "bg-muted font-semibold text-foreground hover:bg-muted",
          )}
        >
          {item.label}
          <Count value={item.count ?? 0} muted={item.countMuted} className={item.countClass} />
        </Link>
      ))}
    </nav>
  );
}
