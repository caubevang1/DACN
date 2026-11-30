import type { Metadata } from "next";
import AdminGuard from "@/components/admin/AdminGuard";
import JobList from "@/components/admin/JobList";

export const metadata: Metadata = { title: "Tác vụ nền · Music Box Hà Nội" };

export default function AdminJobsPage() {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Tác vụ nền</h1>
      <AdminGuard>
        <JobList />
      </AdminGuard>
    </main>
  );
}
