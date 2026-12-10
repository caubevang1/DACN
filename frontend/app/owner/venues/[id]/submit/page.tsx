import type { Metadata } from "next";
import { Suspense } from "react";
import { Loading } from "@/components/common/Loading";
import OwnerSubmit from "@/components/owner/OwnerSubmit";

export const metadata: Metadata = { title: "Gửi bài mới · Music Box Hà Nội" };

export default function SubmitPage({ params }: PageProps<"/owner/venues/[id]/submit">) {
  return (
    <Suspense fallback={<Loading />}>
      <OwnerSubmit params={params} />
    </Suspense>
  );
}
