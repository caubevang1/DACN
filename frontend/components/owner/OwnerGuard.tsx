"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { Loading } from "@/components/common/Loading";
import { Notice } from "@/components/common/Notice";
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
    return <Loading label="Đang kiểm tra quyền truy cập…" />;
  }
  if (requireOwner && !user.owner) {
    return (
      <Notice tone="warning">
        Trang này dành cho chủ quán đã được xác nhận.{" "}
        <Link href="/owner" className="font-medium underline">
          Gửi yêu cầu nhận quán
        </Link>
      </Notice>
    );
  }
  return <>{children}</>;
}
