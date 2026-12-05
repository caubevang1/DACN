"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import NotificationBell from "@/components/layout/NotificationBell";
import { useAuth } from "@/lib/auth/AuthProvider";

export default function SiteHeader() {
  const { status, user, logout } = useAuth();
  const router = useRouter();

  async function handleLogout() {
    await logout();
    router.replace("/");
  }

  return (
    <header className="border-b border-zinc-200 dark:border-zinc-800">
      <nav className="mx-auto flex w-full max-w-5xl items-center justify-between gap-4 px-6 py-3 text-sm">
        <Link href="/" className="text-base font-bold tracking-tight">
          Music Box Hà Nội
        </Link>

        <div className="flex items-center gap-4">
          {status === "loading" ? (
            <span className="h-5 w-24 animate-pulse rounded bg-zinc-200 dark:bg-zinc-800" aria-hidden />
          ) : user ? (
            <>
              {user.role === "ADMIN" && (
                <Link href="/admin/venues" className="hover:underline">
                  Quản trị
                </Link>
              )}
              {user.owner && (
                <Link href="/owner" className="hover:underline">
                  Quán của tôi
                </Link>
              )}
              <Link href="/booking" className="hover:underline">
                Đơn của tôi
              </Link>
              <NotificationBell />
              <Link href="/account" className="font-medium hover:underline">
                {user.displayName}
              </Link>
              <button type="button" onClick={handleLogout} className="text-zinc-500 hover:text-zinc-900 dark:hover:text-zinc-100">
                Đăng xuất
              </button>
            </>
          ) : (
            <>
              <Link href="/login" className="hover:underline">
                Đăng nhập
              </Link>
              <Link
                href="/register"
                className="rounded-lg bg-zinc-900 px-3 py-1.5 font-semibold text-white hover:bg-zinc-700 dark:bg-zinc-100 dark:text-zinc-900"
              >
                Đăng ký
              </Link>
            </>
          )}
        </div>
      </nav>
    </header>
  );
}
