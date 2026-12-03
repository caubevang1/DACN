import type { Metadata } from "next";
import { Suspense } from "react";
import OwnerConfirm from "@/components/owner/OwnerConfirm";

export const metadata: Metadata = { title: "Xác nhận thay đổi · Music Box Hà Nội" };

export default function ConfirmPage({ params }: PageProps<"/owner/venues/[id]/confirm">) {
  return (
    <>
      <h1 className="text-2xl font-bold tracking-tight">Xác nhận thay đổi</h1>
      <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải…</p>}>
        <OwnerConfirm params={params} />
      </Suspense>
    </>
  );
}
