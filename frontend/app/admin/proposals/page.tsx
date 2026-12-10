import type { Metadata } from "next";
import ProposalQueue from "@/components/admin/ProposalQueue";

export const metadata: Metadata = { title: "Đề xuất chờ duyệt · Music Box Hà Nội" };

export default function AdminProposalsPage() {
  return <ProposalQueue />;
}
