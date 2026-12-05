"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

/** Tabs of one venue in the owner portal; the venue id comes from the path. */
export default function OwnerVenueNav() {
  const pathname = usePathname();
  const venueId = /^\/owner\/venues\/(\d+)/.exec(pathname)?.[1];
  if (!venueId) return null;
  const base = `/owner/venues/${venueId}`;
  const links = [
    { href: `${base}/schedule`, label: "Lịch đặt" },
    { href: base, label: "Thông tin và bảng giá" },
    { href: `${base}/submit`, label: "Gửi bài mới" },
    { href: `${base}/confirm`, label: "Xác nhận thay đổi" },
  ];
  return (
    <nav aria-label="Quản lý quán" className="flex flex-wrap gap-2 text-sm">
      <Link href="/owner" className="rounded-full px-3 py-1 text-zinc-500 hover:text-zinc-900 dark:hover:text-zinc-100">
        ← Quán của tôi
      </Link>
      {links.map((l) => {
        const active = pathname === l.href;
        return (
          <Link
            key={l.href}
            href={l.href}
            aria-current={active ? "page" : undefined}
            className={`rounded-full px-3 py-1 ${active ? "bg-zinc-900 text-white dark:bg-zinc-100 dark:text-zinc-900" : "border border-zinc-300 dark:border-zinc-700"}`}
          >
            {l.label}
          </Link>
        );
      })}
    </nav>
  );
}
