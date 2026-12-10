import type { Metadata } from "next";
import { Suspense } from "react";
import EditVenue from "@/components/admin/EditVenue";
import { Loading } from "@/components/common/Loading";

export const metadata: Metadata = { title: "Sửa quán · Music Box Hà Nội" };

export default function EditVenuePage({ params }: PageProps<"/admin/venues/[id]">) {
  return (
    <Suspense fallback={<Loading />}>
      <EditVenue params={params} />
    </Suspense>
  );
}
