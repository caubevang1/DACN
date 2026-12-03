import type { Metadata } from "next";
import { Suspense } from "react";
import OwnerGuard from "@/components/owner/OwnerGuard";
import OwnerShare from "@/components/owner/OwnerShare";

export const metadata: Metadata = { title: "Gửi bài được chia sẻ · Music Box Hà Nội" };

export default function SharePage() {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Gửi bài mới</h1>
      <OwnerGuard>
        <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải…</p>}>
          <OwnerShare />
        </Suspense>
      </OwnerGuard>
    </main>
  );
}
