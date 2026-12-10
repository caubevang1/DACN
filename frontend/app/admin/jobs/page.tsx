import type { Metadata } from "next";
import JobList from "@/components/admin/JobList";

export const metadata: Metadata = { title: "Tác vụ nền · Music Box Hà Nội" };

export default function AdminJobsPage() {
  return <JobList />;
}
