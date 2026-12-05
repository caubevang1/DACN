import type { Metadata } from "next";
import Link from "next/link";
import { Suspense } from "react";
import BookingPanel from "@/components/booking/BookingPanel";

export const metadata: Metadata = { title: "Đặt phòng · Music Box Hà Nội" };

export default function BookPage({ params }: PageProps<"/venues/[slug]/book">) {
  return (
    <main className="mx-auto flex w-full max-w-5xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải…</p>}>
        <BackLink params={params} />
      </Suspense>
      <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải lịch trống…</p>}>
        <BookingPanel params={params} />
      </Suspense>
    </main>
  );
}

async function BackLink({ params }: { params: PageProps<"/venues/[slug]/book">["params"] }) {
  const { slug } = await params;
  return (
    <Link href={`/venues/${slug}`} className="text-sm text-zinc-500 hover:underline">
      ← Thông tin quán
    </Link>
  );
}
