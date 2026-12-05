import type { Metadata } from "next";
import MyBookings from "@/components/booking/MyBookings";
import OwnerGuard from "@/components/owner/OwnerGuard";

export const metadata: Metadata = { title: "Đơn đặt phòng của tôi · Music Box Hà Nội" };

export default function MyBookingsPage() {
  return (
    <main className="mx-auto flex w-full max-w-3xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Đơn đặt phòng của tôi</h1>
      <OwnerGuard requireOwner={false}>
        <MyBookings />
      </OwnerGuard>
    </main>
  );
}
