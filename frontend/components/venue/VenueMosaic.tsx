"use client";

import { Clock, Tag } from "lucide-react";
import { VenueThumb } from "@/components/common/VenueThumb";
import { useHanoiNow } from "@/hooks/use-hanoi-now";
import { formatMoney } from "@/lib/types/booking";
import type { VenueDetail } from "@/lib/types/venue";
import { cn } from "@/lib/utils";
import { hoursOfDay, weekdayLong } from "@/lib/venue/format";

type Props = { venue: VenueDetail; priceFrom: number | null };

/** Desktop picture block: the venue picture (or monogram) with today's hours and the lowest price beside it. */
export default function VenueMosaic({ venue, priceFrom }: Props) {
  const now = useHanoiNow();

  return (
    <div className="relative hidden h-[420px] grid-cols-[3fr_1fr] grid-rows-2 gap-2 overflow-hidden rounded-card md:grid">
      <div className="row-span-2">
        <VenueThumb name={venue.name} src={venue.avatarUrl} muted={venue.status === "CLOSED"} className="size-full rounded-none text-[120px]" />
      </div>
      <Tile icon={Clock} label={now ? `Hôm nay, ${weekdayLong(now.weekday).toLowerCase()}` : "Hôm nay"}>
        {now ? hoursOfDay(venue.openingHours, now.weekday) : "…"}
      </Tile>
      <Tile icon={Tag} label="Giá từ" accent>
        {priceFrom != null ? (
          <>
            {formatMoney(priceFrom)}
            <span className="text-sm font-normal">/giờ</span>
          </>
        ) : (
          <span className="text-lg">Chưa có bảng giá</span>
        )}
      </Tile>
    </div>
  );
}

function Tile({ icon: Icon, label, accent = false, children }: { icon: typeof Clock; label: string; accent?: boolean; children: React.ReactNode }) {
  return (
    <div className={cn("flex flex-col justify-between p-5", accent ? "bg-accent" : "bg-background")}>
      <small className={cn("flex items-center gap-1.5 text-[13px]", accent ? "text-accent-foreground" : "text-text-secondary")}>
        <Icon className="size-4" aria-hidden />
        {label}
      </small>
      <b className={cn("text-[22px] leading-7 font-semibold tabular-nums", accent && "text-violet-950")}>{children}</b>
    </div>
  );
}
