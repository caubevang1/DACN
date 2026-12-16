"use client";

import { useState } from "react";
import { useIsMobile } from "@/hooks/use-media-query";
import type { RoomSize } from "@/lib/booking/sizes";
import { slotCount, slotStart } from "@/lib/booking/slots";
import type { Availability } from "@/lib/types/booking";
import { formatTime } from "@/lib/types/pipeline";
import { cn } from "@/lib/utils";

/** Look of a booked slot to a customer, and of a stray taken slot on the owner's board. */
export const HATCHED = "bg-[repeating-linear-gradient(135deg,#e4e4e7_0_2px,#fafafa_2px_7px)]";
/** Height of a room row. */
export const ROW_HEIGHT = "h-[60px] max-md:h-[50px]";

/** room name column and slot width: desktop, then mobile */
const SIZES = { desktop: { room: 160, slot: 52 }, mobile: { room: 92, slot: 44 } };
/** room for the closing time label, centred on the last line */
const END_PAD = 24;
const SLOT_MS = 30 * 60 * 1000;

/** "9:00", "19:30" (no leading zero) */
const clock = (ms: number) => formatTime(new Date(ms).toISOString()).replace(/^0/, "");

type Props = {
  grid: Availability;
  /** the rooms, as TimeRow */
  children: React.ReactNode;
};

/**
 * Frame of the customer's booking grid and the owner's schedule: a table with one row per room and one column per
 * 30 minutes. The time band on top is one strip with each time centred on the vertical line where it starts, so a
 * cell is the half hour between two lines.
 */
export function TimeTable({ grid, children }: Props) {
  const count = slotCount(grid);
  const from = slotStart(grid, 0);
  // line i is the start of slot i; the last line is the closing time
  const lines = Array.from({ length: count + 1 }, (_, i) => from + i * SLOT_MS);
  const [scrolled, setScrolled] = useState(false);
  const { room: ROOM_WIDTH, slot: SLOT_WIDTH } = SIZES[useIsMobile() ? "mobile" : "desktop"];
  return (
    <div className="overflow-x-auto rounded-[14px] border border-divider" onScroll={(e) => setScrolled(e.currentTarget.scrollLeft > 0)}>
      {/* fixed layout: every slot column has the same width, so line i sits at i / count of the band */}
      <table className="min-w-full table-fixed border-collapse text-[13px]" style={{ width: ROOM_WIDTH + count * SLOT_WIDTH + END_PAD }}>
        <colgroup>
          <col style={{ width: ROOM_WIDTH }} />
          {lines.slice(1).map((t) => (
            <col key={t} style={{ width: SLOT_WIDTH }} />
          ))}
          <col style={{ width: END_PAD }} />
        </colgroup>
        <thead>
          <tr className="bg-card">
            {/* empty corner; unscrolled, its last 28px stay see-through so the first time, half over it, shows */}
            <th
              aria-hidden
              className={cn(
                "sticky left-0 z-20 p-0",
                scrolled ? "bg-card" : "bg-[linear-gradient(to_right,var(--card)_calc(100%-28px),transparent_calc(100%-28px))]",
              )}
            />
            <th colSpan={count} scope="colgroup" className="relative h-14 p-0 font-normal text-text-secondary tabular-nums max-md:h-11">
              {lines.map((t, i) => (
                <span key={t} className="absolute inset-y-0 z-10 -translate-x-1/2" style={{ left: `${(i / count) * 100}%` }}>
                  <span className="absolute top-3.5 left-1/2 -translate-x-1/2 whitespace-nowrap max-md:top-2">{clock(t)}</span>
                  <span className="absolute bottom-0 left-1/2 h-2 w-px -translate-x-1/2 bg-border-input" aria-hidden />
                </span>
              ))}
            </th>
            <th aria-hidden className="p-0" />
          </tr>
        </thead>
        <tbody className="divide-y divide-divider border-t border-divider">{children}</tbody>
      </table>
    </div>
  );
}

/** One room: the sticky name cell, its slot cells (children), then the empty cell under the closing time. */
export function TimeRow({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <tr>
      <td className="sticky left-0 z-10 truncate border-r border-divider bg-card px-4 text-[15px] font-medium max-md:px-2.5 max-md:text-[13px]">
        {label}
      </td>
      {children}
      <td aria-hidden />
    </tr>
  );
}

/** Colour swatches ([swatch classes, text]), then what each size letter in the room names means. */
export function TimeLegend({ items, sizes }: { items: [string, string][]; sizes: Map<number, RoomSize> }) {
  return (
    <div className="flex flex-col gap-3 text-sm text-text-secondary max-md:text-xs">
      <div className="flex flex-wrap items-center gap-x-6 gap-y-2">
        {items.map(([cls, text]) => (
          <span key={text} className="flex items-center gap-1.5">
            <span className={cn("inline-block size-[18px] rounded-[5px] border border-border-soft max-md:size-3.5", cls)} aria-hidden />
            {text}
          </span>
        ))}
      </div>
      {sizes.size > 0 && (
        <dl className="flex flex-wrap items-center gap-x-7 gap-y-1 text-[15px] max-md:text-[13px]" aria-label="Cỡ phòng">
          {[...sizes.values()].map((s) => (
            <div key={s.code} className="flex items-center gap-1.5">
              <dt className="font-semibold text-foreground">{s.code}:</dt>
              <dd>
                {s.name} ({s.minCapacity === s.maxCapacity ? s.maxCapacity : `${s.minCapacity}–${s.maxCapacity}`} người)
              </dd>
            </div>
          ))}
        </dl>
      )}
    </div>
  );
}
