"use client";

import { CalendarDays } from "lucide-react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Suspense } from "react";
import { adminNavItems } from "@/components/admin/adminNav";
import { useAdminSummary } from "@/components/admin/useAdminSummary";
import { ownerNavItems } from "@/components/owner/ownerNav";
import { useCurrentOwnerVenue } from "@/components/owner/useCurrentOwnerVenue";
import { Badge } from "@/components/ui/badge";
import { useAuth } from "@/lib/auth/AuthProvider";
import { HeaderActions, HeaderLink } from "./header/HeaderActions";
import { HeaderFrame } from "./header/HeaderFrame";
import { HomeTabs } from "./header/HomeTabs";
import { PillNav } from "./header/PillNav";
import MobileTabBar from "./MobileTabBar";
import { useUnreadNotifications } from "./useUnreadNotifications";

/** Pages with their own top bar on mobile: home search, map, a venue and its booking page. */
const OWN_MOBILE_BAR = [/^\/$/, /^\/map$/, /^\/venues\/[^/]+(\/book)?$/];

/**
 * Site header in four variants (style A): home (list/map tabs), guest (logo and actions only), owner and admin
 * (pill navigation). The path is only known at request time on dynamic routes, so a bare frame stands in while prerendering.
 */
export default function SiteHeader() {
  return (
    <Suspense fallback={<HeaderFrame />}>
      <HeaderBar />
    </Suspense>
  );
}

function HeaderBar() {
  const { status, user, logout } = useAuth();
  const router = useRouter();
  const pathname = usePathname();
  const unread = useUnreadNotifications(user != null);
  const under = (prefix: string) => pathname === prefix || pathname.startsWith(prefix + "/");

  const actions = (lead: React.ReactNode) => (
    <HeaderActions
      status={status === "loading" ? "loading" : "ready"}
      user={user}
      unread={unread}
      lead={lead}
      onLogout={async () => {
        await logout();
        router.replace("/");
      }}
    />
  );

  let header: React.ReactNode;
  if (under("/admin") && user?.role === "ADMIN") {
    header = <AdminHeader pathname={pathname} actions={actions(<HeaderLink href="/">Về trang tìm quán</HeaderLink>)} />;
  } else if (under("/owner") && user?.owner) {
    header = <OwnerHeader pathname={pathname} actions={actions(<HeaderLink href="/">Chế độ khách</HeaderLink>)} />;
  } else {
    header = <GuestHeader pathname={pathname} actions={actions(<HeaderLink href="/booking" icon={CalendarDays}>Đơn của tôi</HeaderLink>)} />;
  }

  return (
    <>
      {header}
      <MobileTabBar signedIn={user != null} unread={unread} />
    </>
  );
}

function GuestHeader({ pathname, actions }: { pathname: string; actions: React.ReactNode }) {
  const params = useSearchParams();
  const home = pathname === "/" || pathname === "/map";
  const center = home ? <HomeTabs onMap={pathname === "/map"} query={params.size > 0 ? `?${params.toString()}` : ""} /> : null;
  return <HeaderFrame center={center} actions={actions} desktopOnly={OWN_MOBILE_BAR.some((r) => r.test(pathname))} />;
}

function AdminHeader({ pathname, actions }: { pathname: string; actions: React.ReactNode }) {
  const items = adminNavItems(pathname, useAdminSummary(true));
  return (
    <HeaderFrame
      wideCenter
      logoExtra={
        <Badge variant="neutral" className="hidden xl:inline-flex">
          Quản trị
        </Badge>
      }
      center={<PillNav items={items} label="Quản trị" />}
      below={<PillNav items={items} label="Quản trị" scroll />}
      actions={actions}
    />
  );
}

function OwnerHeader({ pathname, actions }: { pathname: string; actions: React.ReactNode }) {
  const items = ownerNavItems(pathname, useCurrentOwnerVenue(pathname).current);
  return (
    <HeaderFrame center={<PillNav items={items} label="Chủ quán" />} below={<PillNav items={items} label="Chủ quán" scroll />} actions={actions} />
  );
}
