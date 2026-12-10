import type { Metadata } from "next";
import { Suspense } from "react";
import { Loading } from "@/components/common/Loading";
import { PageContainer } from "@/components/common/PageContainer";
import OwnerGuard from "@/components/owner/OwnerGuard";
import RequestForm from "@/components/owner/RequestForm";

export const metadata: Metadata = { title: "Yêu cầu gỡ thông tin · Music Box Hà Nội" };

export default function RemovalRequestPage() {
  return (
    <PageContainer className="max-w-[720px]">
      <OwnerGuard requireOwner={false}>
        {/* useSearchParams needs Suspense */}
        <Suspense fallback={<Loading />}>
          <RequestForm kind="removal" />
        </Suspense>
      </OwnerGuard>
    </PageContainer>
  );
}
