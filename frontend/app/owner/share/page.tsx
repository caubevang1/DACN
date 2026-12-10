import type { Metadata } from "next";
import { Suspense } from "react";
import { Loading } from "@/components/common/Loading";
import { PageContainer } from "@/components/common/PageContainer";
import { PageHeader } from "@/components/common/PageHeader";
import OwnerGuard from "@/components/owner/OwnerGuard";
import OwnerShare from "@/components/owner/OwnerShare";

export const metadata: Metadata = { title: "Gửi bài được chia sẻ · Music Box Hà Nội" };

export default function SharePage() {
  return (
    <PageContainer width="form">
      <PageHeader title="Gửi bài mới" description="Kiểm tra nội dung được chia sẻ rồi gửi cho quán của bạn." />
      <OwnerGuard>
        <Suspense fallback={<Loading />}>
          <OwnerShare />
        </Suspense>
      </OwnerGuard>
    </PageContainer>
  );
}
