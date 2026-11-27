import type { Metadata } from "next";
import { Suspense } from "react";
import AdminGuard from "@/components/admin/AdminGuard";
import EditVenue from "@/components/admin/EditVenue";

export const metadata: Metadata = { title: "Sửa quán · Music Box Hà Nội" };

export default function EditVenuePage({ params }: PageProps<"/admin/venues/[id]">) {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <AdminGuard>
        <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải…</p>}>
          <EditVenue params={params} />
        </Suspense>
      </AdminGuard>
    </main>
  );
}
