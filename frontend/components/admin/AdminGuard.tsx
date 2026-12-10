"use client";

import { ShieldX } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { EmptyState } from "@/components/common/EmptyState";
import { Loading } from "@/components/common/Loading";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/lib/auth/AuthProvider";

/** Renders children for admins only. The backend still enforces access on every /api/admin call. */
export default function AdminGuard({ children }: { children: React.ReactNode }) {
  const { status, user } = useAuth();
  const router = useRouter();

  useEffect(() => {
    // read the path on redirect (not usePathname, so dynamic pages can still prerender the shell)
    if (status === "anonymous") router.replace(`/login?next=${encodeURIComponent(window.location.pathname)}`);
  }, [status, router]);

  if (status !== "authenticated" || !user) {
    return (
      <main className="flex flex-1 items-center justify-center p-6">
        <Loading label="Đang kiểm tra quyền truy cập…" />
      </main>
    );
  }
  if (user.role !== "ADMIN") {
    return (
      <main className="flex flex-1 items-center justify-center p-6">
        <EmptyState
          icon={ShieldX}
          title="Trang này chỉ dành cho quản trị viên"
          description="Tài khoản của bạn không có quyền quản trị."
          action={
            <Button asChild size="sm">
              <Link href="/">Về trang tìm quán</Link>
            </Button>
          }
        />
      </main>
    );
  }
  return <>{children}</>;
}
