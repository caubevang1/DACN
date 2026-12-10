"use client";

import { useState } from "react";
import { useIsMobile } from "@/hooks/use-media-query";
import { roomLabel, type RoomSize } from "@/lib/booking/sizes";
import { slotCount, slotPrice, slotStart, slotStatus, toggleSlot, type SlotSelection } from "@/lib/booking/slots";
import type { Availability } from "@/lib/types/booking";
import { formatMoney } from "@/lib/types/booking";
import { formatTime } from "@/lib/types/pipeline";
import { cn } from "@/lib/utils";

type Props = {
  grid: Availability;
  /** size letter of each room type, from roomSizes */
  sizes: Map<number, RoomSize>;
  /** at most one range per room */
  selections: SlotSelection[];
  /** Without it the grid is read-only (the venue does not take online bookings that day). */
  onChange?: (selections: SlotSelection[]) => void;
};

const STATUS_TEXT = { FREE: "trống", BUSY: "đã có người đặt", CLOSED: "ngoài giờ mở cửa", PAST: "đã qua" } as const;
const HATCHED = "bg-[repeating-linear-gradient(135deg,#e4e4e7_0_2px,#fafafa_2px_7px)]";
/** room name column and slot width: desktop, then mobile */
const SIZES = { desktop: { room: 160, slot: 52 }, mobile: { room: 92, slot: 44 } };
/** room for the closing time label, centred on the last line */
const END_PAD = 24;
const SLOT_MS = 30 * 60 * 1000;

/** "9:00", "19:30" (no leading zero) */
const clock = (ms: number) => formatTime(new Date(ms).toISOString()).replace(/^0/, "");

/**
 * Customer grid: a table with one row per room and one column per 30 minutes. The time band on top is one strip
 * with each time centred on the vertical line where it starts, so a cell is the half hour between two lines. A click
 * toggles a slot; each room keeps one range of consecutive slots, several rooms can be picked.
 */
export default function SlotGrid({ grid, sizes, selections, onChange }: Props) {
  const count = slotCount(grid);
  const slots = Array.from({ length: count }, (_, i) => i);
  // line i is the start of slot i; the last line is the closing time
  const lines = Array.from({ length: count + 1 }, (_, i) => slotStart(grid, 0) + i * SLOT_MS);
  const [scrolled, setScrolled] = useState(false);
  const { room: ROOM_WIDTH, slot: SLOT_WIDTH } = SIZES[useIsMobile() ? "mobile" : "desktop"];
  return (
    <div className="overflow-x-auto rounded-[14px] border border-divider" onScroll={(e) => setScrolled(e.currentTarget.scrollLeft > 0)}>
      {/* fixed layout: every slot column has the same width, so line i sits at i / count of the band */}
      <table className="min-w-full table-fixed border-collapse text-[13px]" style={{ width: ROOM_WIDTH + count * SLOT_WIDTH + END_PAD }}>
        <colgroup>
          <col style={{ width: ROOM_WIDTH }} />
          {slots.map((i) => (
            <col key={i} style={{ width: SLOT_WIDTH }} />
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
                  <span className="absolute top-3.5 left-1/2 max-md:top-2 -translate-x-1/2 whitespace-nowrap">{clock(t)}</span>
                  <span className="absolute bottom-0 left-1/2 h-2 w-px -translate-x-1/2 bg-border-input" aria-hidden />
                </span>
              ))}
            </th>
            <th aria-hidden className="p-0" />
          </tr>
        </thead>
        <tbody className="divide-y divide-divider border-t border-divider">
          {grid.rooms.map((room) => {
            const mine = selections.find((s) => s.roomId === room.id);
            return (
              <tr key={room.id}>
                <td className="sticky left-0 z-10 truncate border-r border-divider bg-card px-4 text-[15px] font-medium max-md:px-2.5 max-md:text-[13px]">
                  {roomLabel(room, sizes)}
                </td>
                {slots.map((i) => {
                  const status = slotStatus(room, i);
                  if (status === "CLOSED" || status === "PAST") {
                    return <td key={i} className="border-r border-divider bg-muted" title="Đã qua / Ngoài giờ" />;
                  }
                  if (status === "BUSY") return <td key={i} className={cn("border-r border-divider", HATCHED)} title="Đã có người đặt" />;
                  const selected = mine != null && i >= mine.from && i <= mine.to;
                  const price = slotPrice(room, i);
                  const time = formatTime(new Date(slotStart(grid, i)).toISOString());
                  return (
                    <td key={i} className="border-r border-divider p-0">
                      <button
                        type="button"
                        aria-label={`${room.name} ${time}: ${selected ? "đang chọn" : STATUS_TEXT[status]}${price != null ? `, ${formatMoney(price)} một giờ` : ""}`}
                        aria-pressed={selected}
                        disabled={!onChange}
                        onClick={() => onChange?.(toggleSlot(selections, room, i))}
                        className={cn(
                          "block h-[60px] w-full cursor-pointer max-md:h-[50px] transition-colors outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-inset disabled:cursor-not-allowed",
                          selected ? "bg-primary hover:bg-primary-hover" : "bg-card hover:bg-accent",
                        )}
                      />
                    </td>
                  );
                })}
                <td aria-hidden />
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

const LEGEND: [string, string][] = [
  ["border bg-card", "Trống"],
  ["border border-primary bg-primary", "Đang chọn"],
  [`border ${HATCHED}`, "Đã có người đặt"],
  ["border bg-muted", "Đã qua / Ngoài giờ"],
];

/** Colour legend, then what each size letter in the room names means. */
export function SlotLegend({ sizes }: { sizes: Map<number, RoomSize> }) {
  return (
    <div className="flex flex-col gap-3 text-sm text-text-secondary max-md:text-xs">
      <div className="flex flex-wrap items-center gap-x-6 gap-y-2">
        {LEGEND.map(([cls, text]) => (
          <span key={text} className="flex items-center gap-1.5">
            <span className={cn("inline-block size-[18px] rounded-[5px] border-border-soft max-md:size-3.5", cls)} aria-hidden />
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
