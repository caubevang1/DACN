"use client";

import { Bell, CalendarDays, Map, Search, UserRound } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Count } from "@/components/common/Count";
import { cn } from "@/lib/utils";

/** The venue, booking and listing editor pages (their own sticky bars) and admin pages (their own navigation). */
const HIDDEN = [/^\/admin(\/|$)/, /^\/venues\/[^/]+(\/book)?$/, /^\/owner\/venues\/\d+$/];

/** Bottom navigation below md: Khám phá · Bản đồ · Đơn của tôi · Thông báo · Tài khoản. */
export default function MobileTabBar({ signedIn, unread }: { signedIn: boolean; unread: number }) {
  const pathname = usePathname();
  if (HIDDEN.some((re) => re.test(pathname))) return null;
  const tabs = [
    { href: "/", label: "Khám phá", icon: Search, active: pathname === "/" || pathname.startsWith("/chains") },
    { href: "/map", label: "Bản đồ", icon: Map, active: pathname === "/map" },
    { href: "/booking", label: "Đơn của tôi", icon: CalendarDays, active: pathname.startsWith("/booking") },
    { href: "/notifications", label: "Thông báo", icon: Bell, active: pathname.startsWith("/notifications"), count: unread },
    {
      href: signedIn ? "/account" : "/login",
      label: "Tài khoản",
      icon: UserRound,
      active: ["/account", "/login", "/register", "/saved"].some((p) => pathname.startsWith(p)),
    },
  ];
  return (
    <nav
      aria-label="Điều hướng chính"
      className="fixed inset-x-0 bottom-0 z-40 flex h-16 border-t border-divider bg-card pb-[env(safe-area-inset-bottom)] md:hidden"
    >
      {tabs.map(({ href, label, icon: Icon, active, count }) => (
        <Link
          key={label}
          href={href}
          aria-current={active ? "page" : undefined}
          aria-label={count ? `${label}, ${count} chưa đọc` : undefined}
          className={cn(
            "relative flex flex-1 flex-col items-center gap-[3px] pt-2 text-[10px] font-semibold text-muted-foreground",
            active && "text-primary",
          )}
        >
          <Icon className="size-[22px]" aria-hidden />
          {label}
          {count ? <Count value={count} className="absolute top-1 left-[54%]" /> : null}
        </Link>
      ))}
    </nav>
  );
}
