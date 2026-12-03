import type { Metadata } from "next";
import { Suspense } from "react";
import OwnerGuard from "@/components/owner/OwnerGuard";
import RequestForm from "@/components/owner/RequestForm";

export const metadata: Metadata = { title: "Yêu cầu gỡ thông tin · Music Box Hà Nội" };

export default function RemovalRequestPage() {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Yêu cầu gỡ thông tin</h1>
      <p className="max-w-2xl text-sm text-zinc-500">Thông tin về quán sai hoặc quán không muốn xuất hiện? Gửi yêu cầu, quản trị viên sẽ xem và xử lý.</p>
      <OwnerGuard requireOwner={false}>
        {/* useSearchParams needs Suspense */}
        <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải…</p>}>
          <RequestForm kind="removal" />
        </Suspense>
      </OwnerGuard>
    </main>
  );
}
