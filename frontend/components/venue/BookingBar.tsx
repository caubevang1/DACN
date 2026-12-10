"use client";

import Link from "next/link";
import { Button } from "@/components/ui/button";
import { useTonightSlots } from "@/lib/booking/useTonight";
import { formatMoney, hanoiToday } from "@/lib/types/booking";

/** Below the desktop layout (no side column): price, tonight's first free time and the booking button, stuck to the bottom of the screen. */
export default function BookingBar({ slug, from }: { slug: string; from: number | null }) {
  const slots = useTonightSlots(slug);
  const first = slots?.[0];
  const book = `/venues/${slug}/book`;
  return (
    <div className="fixed inset-x-0 bottom-0 z-30 flex h-[84px] items-center justify-between gap-3 border-t border-divider bg-card px-5 pb-[env(safe-area-inset-bottom)] md:px-12 lg:hidden">
      <div className="flex min-w-0 flex-col">
        {from != null ? (
          <span className="tabular-nums">
            <b className="text-base font-semibold">{formatMoney(from)}</b>
            <span className="text-sm text-text-secondary">/giờ</span>
          </span>
        ) : (
          <span className="text-sm text-text-secondary">Chưa có bảng giá</span>
        )}
        <Link
          href={first ? `${book}?date=${hanoiToday()}&from=${first}` : book}
          className="truncate text-sm font-medium underline underline-offset-2"
        >
          {slots == null ? "Đang xem giờ trống…" : first ? `Hôm nay · còn trống từ ${first}` : "Xem lịch các ngày khác"}
        </Link>
      </div>
      <Button asChild size="lg" className="shrink-0 px-7">
        <Link href={first ? `${book}?date=${hanoiToday()}&from=${first}` : book}>Đặt phòng</Link>
      </Button>
    </div>
  );
}
