"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { useAuth } from "@/lib/auth/AuthProvider";

/** Chỉ hiện nội dung cho quản trị viên. Quyền thật vẫn do backend kiểm tra ở mọi API /api/admin. */
export default function AdminGuard({ children }: { children: React.ReactNode }) {
  const { status, user } = useAuth();
  const router = useRouter();

  useEffect(() => {
    // đọc đường dẫn lúc chuyển hướng (không dùng usePathname để trang có tham số động vẫn dựng sẵn được khung)
    if (status === "anonymous") router.replace(`/login?next=${encodeURIComponent(window.location.pathname)}`);
  }, [status, router]);

  if (status !== "authenticated" || !user) {
    return <p className="text-sm text-zinc-500">Đang kiểm tra quyền truy cập…</p>;
  }
  if (user.role !== "ADMIN") {
    return (
      <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700 dark:border-red-900 dark:bg-red-950 dark:text-red-300">
        Trang này chỉ dành cho quản trị viên.
      </p>
    );
  }
  return <>{children}</>;
}
