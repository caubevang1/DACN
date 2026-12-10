import type { Metadata } from "next";
import { Suspense } from "react";
import AdminVenueList from "@/components/admin/AdminVenueList";
import { Loading } from "@/components/common/Loading";

export const metadata: Metadata = { title: "Quản lý quán · Music Box Hà Nội" };

export default function AdminVenuesPage() {
  return (
    // useSearchParams (?import=1 opens the CSV dialog) needs Suspense
    <Suspense fallback={<Loading />}>
      <AdminVenueList />
    </Suspense>
  );
}
