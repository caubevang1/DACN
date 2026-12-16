"use client";

import { roomLabel, type RoomSize } from "@/lib/booking/sizes";
import { slotCount, slotPrice, slotStart, slotStatus, toggleSlot, type SlotSelection } from "@/lib/booking/slots";
import type { Availability } from "@/lib/types/booking";
import { formatMoney } from "@/lib/types/booking";
import { formatTime } from "@/lib/types/pipeline";
import { cn } from "@/lib/utils";
import { HATCHED, ROW_HEIGHT, TimeLegend, TimeRow, TimeTable } from "./TimeTable";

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

/**
 * Customer grid: a click toggles a slot; each room keeps one range of consecutive slots, several rooms can be picked.
 */
export default function SlotGrid({ grid, sizes, selections, onChange }: Props) {
  const slots = Array.from({ length: slotCount(grid) }, (_, i) => i);
  return (
    <TimeTable grid={grid}>
      {grid.rooms.map((room) => {
        const mine = selections.find((s) => s.roomId === room.id);
        return (
          <TimeRow key={room.id} label={roomLabel(room, sizes)}>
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
                      "block w-full cursor-pointer transition-colors outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-inset disabled:cursor-not-allowed",
                      ROW_HEIGHT,
                      selected ? "bg-primary hover:bg-primary-hover" : "bg-card hover:bg-accent",
                    )}
                  />
                </td>
              );
            })}
          </TimeRow>
        );
      })}
    </TimeTable>
  );
}

const LEGEND: [string, string][] = [
  ["bg-card", "Trống"],
  ["border-primary bg-primary", "Đang chọn"],
  [HATCHED, "Đã có người đặt"],
  ["bg-muted", "Đã qua / Ngoài giờ"],
];

/** Colour legend, then what each size letter in the room names means. */
export function SlotLegend({ sizes }: { sizes: Map<number, RoomSize> }) {
  return <TimeLegend items={LEGEND} sizes={sizes} />;
}
