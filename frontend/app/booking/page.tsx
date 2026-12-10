import type { Metadata } from "next";
import MyBookings from "@/components/booking/MyBookings";
import { PageContainer } from "@/components/common/PageContainer";
import { PageHeader } from "@/components/common/PageHeader";
import OwnerGuard from "@/components/owner/OwnerGuard";

export const metadata: Metadata = { title: "Đơn của tôi · Music Box Hà Nội" };

export default function MyBookingsPage() {
  return (
    <PageContainer className="gap-10 max-md:gap-4">
      <PageHeader title="Đơn của tôi" />
      <OwnerGuard requireOwner={false}>
        <MyBookings />
      </OwnerGuard>
    </PageContainer>
  );
}
