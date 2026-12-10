import type { PillNavItem } from "@/components/layout/header/PillNav";
import type { AdminSummary } from "@/lib/types/admin";

type Item = { href: string; label: string; count?: (s: AdminSummary) => number; tone?: "muted" | "danger" };

const ITEMS: Item[] = [
  { href: "/admin/venues", label: "Quán" },
  { href: "/admin/sources", label: "Nguồn" },
  { href: "/admin/pages", label: "Fanpage" },
  { href: "/admin/proposals", label: "Đề xuất", count: (s) => s.proposals },
  { href: "/admin/claims", label: "Nhận quán", count: (s) => s.claims, tone: "muted" },
  { href: "/admin/removals", label: "Yêu cầu gỡ", count: (s) => s.removals, tone: "muted" },
  { href: "/admin/jobs", label: "Tác vụ", count: (s) => s.failedJobs, tone: "danger" },
];

/** The admin sections with their counters from /admin/summary. */
export function adminNavItems(pathname: string, summary: AdminSummary | null): PillNavItem[] {
  return ITEMS.map((item) => ({
    href: item.href,
    label: item.label,
    active: pathname === item.href || pathname.startsWith(item.href + "/"),
    count: summary && item.count ? item.count(summary) : 0,
    countMuted: item.tone === "muted",
    countClass: item.tone === "danger" ? "bg-destructive text-white" : undefined,
  }));
}
