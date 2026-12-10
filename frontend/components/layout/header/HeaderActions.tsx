import { Bell, type LucideIcon } from "lucide-react";
import Link from "next/link";
import { Count } from "@/components/common/Count";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import type { User } from "@/lib/types/auth";
import UserMenu from "../UserMenu";

/** A text link in the header's right side ("Đơn của tôi", "Chế độ khách"), with an optional icon before it. */
export function HeaderLink({ href, icon: Icon, children }: { href: string; icon?: LucideIcon; children: React.ReactNode }) {
  return (
    <Link
      href={href}
      className="hidden h-10 items-center gap-2 rounded-full px-3.5 text-sm font-semibold whitespace-nowrap hover:bg-pill-selected md:inline-flex"
    >
      {Icon && <Icon className="size-5" aria-hidden />}
      {children}
    </Link>
  );
}

type Props = {
  status: "loading" | "ready";
  user: User | null;
  unread: number;
  onLogout: () => void;
  /** link before the bell, md and up */
  lead?: React.ReactNode;
};

/** Header right side: a link, the bell with its unread count, the account pill; sign-in links when signed out. */
export function HeaderActions({ status, user, unread, onLogout, lead }: Props) {
  if (status === "loading") return <Skeleton className="h-10 w-28 rounded-full" aria-hidden />;
  if (!user) {
    return (
      <>
        <HeaderLink href="/login">Đăng nhập</HeaderLink>
        <Button asChild size="sm" className="md:h-10 md:px-4">
          <Link href="/register">Đăng ký</Link>
        </Button>
      </>
    );
  }
  return (
    <>
      {lead}
      {/* below md the bottom tab bar has the bell */}
      <Button asChild variant="ghost" size="icon" className="relative hidden rounded-full md:inline-flex">
        <Link href="/notifications" aria-label={unread > 0 ? `Thông báo, ${unread} chưa đọc` : "Thông báo"}>
          <Bell className="size-5" aria-hidden />
          <Count value={unread} className="absolute top-0.5 right-0" />
        </Link>
      </Button>
      <UserMenu user={user} onLogout={onLogout} />
    </>
  );
}
