import type { Metadata } from "next";
import NotificationList from "@/components/layout/NotificationList";
import OwnerGuard from "@/components/owner/OwnerGuard";

export const metadata: Metadata = { title: "Thông báo · Music Box Hà Nội" };

export default function NotificationsPage() {
  return (
    <main className="mx-auto flex w-full max-w-3xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Thông báo</h1>
      <OwnerGuard requireOwner={false}>
        <NotificationList />
      </OwnerGuard>
    </main>
  );
}
