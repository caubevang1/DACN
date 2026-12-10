import type { PillNavItem } from "@/components/layout/header/PillNav";
import type { OwnedVenue } from "@/lib/types/owner";

/** The owner sections; venue pages go to the current venue (none yet: to the owner home). */
export function ownerNavItems(pathname: string, venue: OwnedVenue | null): PillNavItem[] {
  const base = venue ? `/owner/venues/${venue.id}` : "/owner";
  const venuePage = (suffix: string) => (venue ? `${base}${suffix}` : "/owner");
  const at = (href: string) => venue != null && pathname === href;
  return [
    { href: "/owner", label: "Hôm nay", active: pathname === "/owner" },
    { href: venuePage("/schedule"), label: "Lịch", active: at(`${base}/schedule`), count: venue?.pendingBookings ?? 0 },
    { href: venuePage(""), label: "Quán", active: at(base) },
    { href: venuePage("/submit"), label: "Bài đăng", active: at(`${base}/submit`) },
    {
      href: venuePage("/confirm"),
      label: "Thay đổi",
      active: at(`${base}/confirm`),
      count: venue?.awaiting ?? 0,
      countClass: "bg-warning-dot text-amber-950",
    },
  ];
}
