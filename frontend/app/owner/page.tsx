import type { Metadata } from "next";
import { PageContainer } from "@/components/common/PageContainer";
import OwnerGuard from "@/components/owner/OwnerGuard";
import OwnerHome from "@/components/owner/OwnerHome";

export const metadata: Metadata = { title: "Quán của tôi · Music Box Hà Nội" };

export default function OwnerPage() {
  return (
    <PageContainer className="max-w-[1200px]">
      <OwnerGuard requireOwner={false}>
        <OwnerHome />
      </OwnerGuard>
    </PageContainer>
  );
}
