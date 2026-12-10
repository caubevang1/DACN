import type { Metadata } from "next";
import { Suspense } from "react";
import { Loading } from "@/components/common/Loading";
import { PageContainer } from "@/components/common/PageContainer";
import OwnerGuard from "@/components/owner/OwnerGuard";
import RequestForm from "@/components/owner/RequestForm";

export const metadata: Metadata = { title: "Nhận quán · Music Box Hà Nội" };

export default function ClaimRequestPage() {
  return (
    <PageContainer className="max-w-[720px]">
      <OwnerGuard requireOwner={false}>
        {/* useSearchParams needs Suspense */}
        <Suspense fallback={<Loading />}>
          <RequestForm kind="claim" />
        </Suspense>
      </OwnerGuard>
    </PageContainer>
  );
}
