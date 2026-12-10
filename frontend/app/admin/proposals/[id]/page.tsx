import type { Metadata } from "next";
import { Suspense } from "react";
import ProposalReview from "@/components/admin/ProposalReview";
import { Loading } from "@/components/common/Loading";

export const metadata: Metadata = { title: "Duyệt đề xuất · Music Box Hà Nội" };

export default function ProposalPage({ params }: PageProps<"/admin/proposals/[id]">) {
  return (
    <Suspense fallback={<Loading />}>
      <ProposalReview params={params} />
    </Suspense>
  );
}
