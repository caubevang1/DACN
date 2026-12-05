import type { Metadata } from "next";
import { Suspense } from "react";
import OwnerSchedule from "@/components/owner/OwnerSchedule";

export const metadata: Metadata = { title: "Lịch đặt phòng · Music Box Hà Nội" };

export default function SchedulePage({ params }: PageProps<"/owner/venues/[id]/schedule">) {
  return (
    <>
      <h1 className="text-2xl font-bold tracking-tight">Lịch đặt phòng</h1>
      <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải…</p>}>
        <OwnerSchedule params={params} />
      </Suspense>
    </>
  );
}
