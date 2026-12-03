import type { Metadata } from "next";
import { Suspense } from "react";
import OwnerVenuePanel from "@/components/owner/OwnerVenuePanel";

export const metadata: Metadata = { title: "Quản lý quán · Music Box Hà Nội" };

export default function VenuePanelPage({ params }: PageProps<"/owner/venues/[id]">) {
  return (
    <>
      <h1 className="text-2xl font-bold tracking-tight">Quản lý quán</h1>
      <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải…</p>}>
        <OwnerVenuePanel params={params} />
      </Suspense>
    </>
  );
}
