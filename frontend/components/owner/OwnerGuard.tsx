"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { useAuth } from "@/lib/auth/AuthProvider";

/**
 * Signed-in users only; with {@code requireOwner}, only owners of at least one venue.
 * The backend still checks ownership of the venue on every /api/owner call.
 */
export default function OwnerGuard({ children, requireOwner = true }: { children: React.ReactNode; requireOwner?: boolean }) {
  const { status, user } = useAuth();
  const router = useRouter();

  useEffect(() => {
    if (status === "anonymous") router.replace(`/login?next=${encodeURIComponent(window.location.pathname + window.location.search)}`);
  }, [status, router]);

  if (status !== "authenticated" || !user) {
    return <p className="text-sm text-zinc-500">Đang kiểm tra quyền truy cập…</p>;
  }
  if (requireOwner && !user.owner) {
    return (
      <p role="alert" className="rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800 dark:border-amber-900 dark:bg-amber-950 dark:text-amber-200">
        Trang này dành cho chủ quán đã được xác nhận. <Link href="/owner" className="underline">Gửi yêu cầu nhận quán</Link>
      </p>
    );
  }
  return <>{children}</>;
}
