import { List, Map } from "lucide-react";
import Link from "next/link";
import { cn } from "@/lib/utils";

/** Home header centre: the list and the map of the same search (the query string is kept). */
export function HomeTabs({ onMap, query }: { onMap: boolean; query: string }) {
  const tabs = [
    { href: `/${query}`, label: "Danh sách", icon: List, active: !onMap },
    { href: `/map${query}`, label: "Bản đồ", icon: Map, active: onMap },
  ];
  return (
    <nav aria-label="Chế độ xem" className="flex self-stretch">
      {tabs.map(({ href, label, icon: Icon, active }) => (
        <Link
          key={label}
          href={href}
          aria-current={active ? "page" : undefined}
          className={cn(
            "mx-3.5 inline-flex items-center gap-2 border-b-2 border-transparent px-1 text-[15px] font-medium text-muted-foreground hover:text-foreground",
            active && "border-foreground font-semibold text-foreground",
          )}
        >
          <Icon className="size-[18px]" aria-hidden />
          {label}
        </Link>
      ))}
    </nav>
  );
}
