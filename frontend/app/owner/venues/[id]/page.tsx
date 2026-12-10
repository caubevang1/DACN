import type { Metadata } from "next";
import { Suspense } from "react";
import { Loading } from "@/components/common/Loading";
import OwnerVenuePanel from "@/components/owner/OwnerVenuePanel";

export const metadata: Metadata = { title: "Quản lý quán · Music Box Hà Nội" };

export default function VenuePanelPage({ params }: PageProps<"/owner/venues/[id]">) {
  return (
    <Suspense fallback={<Loading />}>
      <OwnerVenuePanel params={params} />
    </Suspense>
  );
}
