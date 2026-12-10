import type { Metadata } from "next";
import { Suspense } from "react";
import BookingPanel from "@/components/booking/BookingPanel";
import { Loading } from "@/components/common/Loading";

export const metadata: Metadata = { title: "Đặt phòng · Music Box Hà Nội" };

export default function BookPage({ params }: PageProps<"/venues/[slug]/book">) {
  return (
    <main className="mx-auto flex w-full max-w-[1280px] flex-1 flex-col px-4 pb-16 md:px-12 md:pt-7">
      <Suspense fallback={<Loading label="Đang tải lịch trống…" />}>
        <BookingPanel params={params} />
      </Suspense>
    </main>
  );
}
