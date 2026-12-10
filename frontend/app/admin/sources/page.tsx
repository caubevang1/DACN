import type { Metadata } from "next";
import SourceIntake from "@/components/admin/SourceIntake";

export const metadata: Metadata = { title: "Nguồn dữ liệu · Music Box Hà Nội" };

export default function AdminSourcesPage() {
  return <SourceIntake />;
}
