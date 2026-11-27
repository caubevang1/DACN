import type { Metadata } from "next";
import AdminGuard from "@/components/admin/AdminGuard";
import VenueEditor from "@/components/admin/VenueEditor";

export const metadata: Metadata = { title: "Thêm quán · Music Box Hà Nội" };

export default function NewVenuePage() {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Thêm quán</h1>
      <AdminGuard>
        <VenueEditor />
      </AdminGuard>
    </main>
  );
}
