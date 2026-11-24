"use client";

import Link from "next/link";
import type { VenueSummary } from "@/lib/types/venue";
import { formatDate, formatDistance, formatPriceRange } from "@/lib/venue/format";

type Props = {
  venue: VenueSummary;
  selected?: boolean;
  onHover?: (id: number | null) => void;
};

export default function VenueCard({ venue, selected, onHover }: Props) {
  const price = formatPriceRange(venue.priceFrom, venue.priceTo);
  const distance = formatDistance(venue.distanceM);
  return (
    <li
      onMouseEnter={() => onHover?.(venue.id)}
      onMouseLeave={() => onHover?.(null)}
      className={`rounded-xl border p-4 transition ${
        selected ? "border-zinc-900 dark:border-zinc-100" : "border-zinc-200 dark:border-zinc-800"
      }`}
    >
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <Link href={`/venues/${venue.slug}`} className="font-semibold hover:underline">
            {venue.name}
          </Link>
          <p className="mt-0.5 truncate text-sm text-zinc-500">{venue.address ?? venue.ward}</p>
        </div>
        {distance && <span className="shrink-0 text-sm text-zinc-500">{distance}</span>}
      </div>

      <div className="mt-3 flex flex-wrap items-center gap-2 text-xs">
        <span
          className={`rounded-full px-2 py-0.5 font-medium ${
            venue.openNow
              ? "bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300"
              : "bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-400"
          }`}
        >
          {venue.openNow ? "Đang mở" : "Đang đóng"}
        </span>
        {venue.hasActiveEvent && (
          <span className="rounded-full bg-amber-100 px-2 py-0.5 font-medium text-amber-800 dark:bg-amber-950 dark:text-amber-300">
            Có ưu đãi / thông báo
          </span>
        )}
        {venue.chain && <span className="text-zinc-500">Chuỗi {venue.chain.name}</span>}
      </div>

      <p className="mt-2 text-sm">
        {price ? (
          <>
            <span className="font-semibold">{price}</span>
            {venue.priceConfirmedAt && (
              <span className="text-zinc-500"> · xác nhận {formatDate(venue.priceConfirmedAt)}</span>
            )}
          </>
        ) : (
          <span className="text-zinc-500">Chưa có bảng giá</span>
        )}
      </p>
    </li>
  );
}
