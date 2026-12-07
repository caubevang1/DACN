import type { Metadata } from "next";
import AdminGuard from "@/components/admin/AdminGuard";
import VenuePageList from "@/components/admin/VenuePageList";

export const metadata: Metadata = { title: "Fanpage · Music Box Hà Nội" };

export default function AdminPagesPage() {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Thu thập fanpage</h1>
      <AdminGuard>
        <VenuePageList />
      </AdminGuard>
    </main>
  );
}
