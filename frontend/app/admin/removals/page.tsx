import type { Metadata } from "next";
import OwnerRequestQueue from "@/components/admin/OwnerRequestQueue";

export const metadata: Metadata = { title: "Yêu cầu gỡ thông tin · Music Box Hà Nội" };

export default function AdminRemovalsPage() {
  return <OwnerRequestQueue kind="removal" />;
}
