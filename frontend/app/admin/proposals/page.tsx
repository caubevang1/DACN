import type { Metadata } from "next";
import AdminGuard from "@/components/admin/AdminGuard";
import ProposalQueue from "@/components/admin/ProposalQueue";

export const metadata: Metadata = { title: "Đề xuất chờ duyệt · Music Box Hà Nội" };

export default function AdminProposalsPage() {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Đề xuất</h1>
      <AdminGuard>
        <ProposalQueue />
      </AdminGuard>
    </main>
  );
}
