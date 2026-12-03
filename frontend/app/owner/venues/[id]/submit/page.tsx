import type { Metadata } from "next";
import { Suspense } from "react";
import OwnerSubmit from "@/components/owner/OwnerSubmit";

export const metadata: Metadata = { title: "Gửi bài mới · Music Box Hà Nội" };

export default function SubmitPage({ params }: PageProps<"/owner/venues/[id]/submit">) {
  return (
    <>
      <h1 className="text-2xl font-bold tracking-tight">Gửi bài mới</h1>
      <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải…</p>}>
        <OwnerSubmit params={params} />
      </Suspense>
    </>
  );
}
