import type { Metadata } from "next";
import OwnerRequestQueue from "@/components/admin/OwnerRequestQueue";

export const metadata: Metadata = { title: "Yêu cầu nhận quán · Music Box Hà Nội" };

export default function AdminClaimsPage() {
  return <OwnerRequestQueue kind="claim" />;
}
