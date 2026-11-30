import type { Metadata } from "next";
import { Suspense } from "react";
import AdminGuard from "@/components/admin/AdminGuard";
import ProposalReview from "@/components/admin/ProposalReview";

export const metadata: Metadata = { title: "Duyệt đề xuất · Music Box Hà Nội" };

export default function ProposalPage({ params }: PageProps<"/admin/proposals/[id]">) {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <AdminGuard>
        <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải…</p>}>
          <ProposalReview params={params} />
        </Suspense>
      </AdminGuard>
    </main>
  );
}
