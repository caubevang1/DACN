import type { Metadata } from "next";
import { PageContainer } from "@/components/common/PageContainer";
import NotificationList from "@/components/layout/NotificationList";
import OwnerGuard from "@/components/owner/OwnerGuard";

export const metadata: Metadata = { title: "Thông báo · Music Box Hà Nội" };

export default function NotificationsPage() {
  return (
    <PageContainer className="max-w-[760px]">
      <OwnerGuard requireOwner={false}>
        <NotificationList />
      </OwnerGuard>
    </PageContainer>
  );
}
