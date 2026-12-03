import type { Metadata } from "next";
import OwnerGuard from "@/components/owner/OwnerGuard";
import OwnerHome from "@/components/owner/OwnerHome";

export const metadata: Metadata = { title: "Quán của tôi · Music Box Hà Nội" };

export default function OwnerPage() {
  return (
    <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <h1 className="text-2xl font-bold tracking-tight">Quán của tôi</h1>
      <OwnerGuard requireOwner={false}>
        <OwnerHome />
      </OwnerGuard>
    </main>
  );
}
