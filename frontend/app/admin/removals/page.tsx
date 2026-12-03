import type { Metadata } from "next";
import AdminGuard from "@/components/admin/AdminGuard";
import OwnerRequestQueue from "@/components/admin/OwnerRequestQueue";

export const metadata: Metadata = { title: "Yêu cầu gỡ thông tin · Music Box Hà Nội" };

export default function AdminRemovalsPage() {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Yêu cầu gỡ thông tin</h1>
      <AdminGuard>
        <OwnerRequestQueue kind="removal" />
      </AdminGuard>
    </main>
  );
}
