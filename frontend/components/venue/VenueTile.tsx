"use client";

import Link from "next/link";
import { VenueThumb } from "@/components/common/VenueThumb";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { SaveHeart } from "@/components/venue/SaveHeart";
import { hanoiToday } from "@/lib/types/booking";
import type { VenueSummary } from "@/lib/types/venue";
import { cn } from "@/lib/utils";
import { NO_HOURS_LABEL, formatDistance, formatVnd, openLine, openState } from "@/lib/venue/format";

type Props = {
  venue: VenueSummary;
  /** 16:10 picture (mobile list, chain page) instead of 4:3 */
  wide?: boolean;
  /** hides the distance (chain page) */
  hideDistance?: boolean;
};

/** Grid card of a venue: picture with the save heart and deal badge, name, address, open status, lowest price. */
export default function VenueTile({ venue: v, wide, hideDistance }: Props) {
  const distance = hideDistance ? null : formatDistance(v.distanceM);
  const state = openState(v);
  const line = openLine(v, hanoiToday());
  return (
    <article className="relative">
      <Link
        href={`/venues/${v.slug}`}
        className="group flex flex-col gap-2.5 rounded-media focus-visible:ring-2 focus-visible:ring-foreground focus-visible:ring-offset-4 focus-visible:outline-none"
      >
        <div className="relative">
          <VenueThumb
            name={v.name}
            src={v.avatarUrl}
            muted={state === "CLOSED"}
            className={cn(
              "w-full rounded-media text-[44px] transition-shadow group-hover:shadow-[0_8px_24px_-10px_rgb(24_24_27/0.3)]",
              wide ? "aspect-[16/10]" : "aspect-[4/3]",
            )}
          />
          {v.hasPromotion && (
            <Badge variant="warning" className="absolute top-3.5 left-3 bg-card">
              Có ưu đãi
            </Badge>
          )}
        </div>
        <div className="flex flex-col gap-0.5 text-sm">
          <div className="flex items-baseline justify-between gap-2">
            <h3 className="truncate text-[15px] font-semibold">{v.name}</h3>
            {distance && <span className="shrink-0 text-muted-foreground tabular-nums">{distance}</span>}
          </div>
          {v.address && <p className="truncate text-muted-foreground">{v.address}</p>}
          <p className="flex items-center gap-1.5">
            {state === "UNKNOWN" ? (
              <span className="text-muted-foreground">{NO_HOURS_LABEL}</span>
            ) : (
              <>
                <span className={cn("size-[7px] shrink-0 rounded-full", state === "OPEN" ? "bg-success-dot" : "bg-zinc-400")} aria-hidden />
                {state === "OPEN" ? "Đang mở" : "Đang đóng"}
                {line && <span className="text-text-secondary"> · {line}</span>}
              </>
            )}
          </p>
          <p className="mt-1 tabular-nums">
            {v.priceFrom != null ? (
              <>
                <b className="font-semibold">Từ {formatVnd(v.priceFrom)}</b>
                <span className="text-muted-foreground"> /giờ</span>
              </>
            ) : (
              <span className="text-muted-foreground">Chưa có bảng giá</span>
            )}
          </p>
        </div>
      </Link>
      <SaveHeart venueId={v.id} name={v.name} className="absolute top-3 right-3" />
    </article>
  );
}

export function VenueTileSkeleton({ wide }: { wide?: boolean }) {
  return (
    <div className="flex flex-col gap-2.5">
      <Skeleton className={cn("w-full rounded-media", wide ? "aspect-[16/10]" : "aspect-[4/3]")} />
      <Skeleton className="h-3.5 w-[70%]" />
      <Skeleton className="h-3 w-1/2" />
    </div>
  );
}
