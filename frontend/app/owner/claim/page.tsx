import type { Metadata } from "next";
import { Suspense } from "react";
import OwnerGuard from "@/components/owner/OwnerGuard";
import RequestForm from "@/components/owner/RequestForm";

export const metadata: Metadata = { title: "Nhận quán · Music Box Hà Nội" };

export default function ClaimRequestPage() {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Nhận quán</h1>
      <p className="max-w-2xl text-sm text-zinc-500">Gửi giấy tờ hoặc ảnh chụp chứng minh bạn là chủ quán. Sau khi quản trị viên duyệt, bạn tự sửa được thông tin, giờ mở cửa và bảng giá.</p>
      <OwnerGuard requireOwner={false}>
        {/* useSearchParams needs Suspense */}
        <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải…</p>}>
          <RequestForm kind="claim" />
        </Suspense>
      </OwnerGuard>
    </main>
  );
}
