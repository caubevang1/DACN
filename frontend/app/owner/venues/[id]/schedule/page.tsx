import type { Metadata } from "next";
import { Suspense } from "react";
import { Loading } from "@/components/common/Loading";
import OwnerSchedule from "@/components/owner/OwnerSchedule";

export const metadata: Metadata = { title: "Lịch đặt phòng · Music Box Hà Nội" };

export default function SchedulePage({ params }: PageProps<"/owner/venues/[id]/schedule">) {
  return (
    <Suspense fallback={<Loading />}>
      <OwnerSchedule params={params} />
    </Suspense>
  );
}
