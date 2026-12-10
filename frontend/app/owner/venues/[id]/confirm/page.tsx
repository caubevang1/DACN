import type { Metadata } from "next";
import { Suspense } from "react";
import { Loading } from "@/components/common/Loading";
import OwnerConfirm from "@/components/owner/OwnerConfirm";

export const metadata: Metadata = { title: "Xác nhận thay đổi · Music Box Hà Nội" };

export default function ConfirmPage({ params }: PageProps<"/owner/venues/[id]/confirm">) {
  return (
    <Suspense fallback={<Loading />}>
      <OwnerConfirm params={params} />
    </Suspense>
  );
}
