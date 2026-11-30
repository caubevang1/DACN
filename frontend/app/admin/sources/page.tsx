import type { Metadata } from "next";
import AdminGuard from "@/components/admin/AdminGuard";
import SourceIntake from "@/components/admin/SourceIntake";

export const metadata: Metadata = { title: "Nguồn dữ liệu · Music Box Hà Nội" };

export default function AdminSourcesPage() {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Nguồn dữ liệu</h1>
      <AdminGuard>
        <SourceIntake />
      </AdminGuard>
    </main>
  );
}
