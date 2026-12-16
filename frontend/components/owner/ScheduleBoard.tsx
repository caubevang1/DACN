"use client";

import { useRef } from "react";
import { HATCHED, ROW_HEIGHT, TimeLegend, TimeRow, TimeTable } from "@/components/booking/TimeTable";
import { initials } from "@/components/layout/UserMenu";
import { roomLabel, type RoomSize } from "@/lib/booking/sizes";
import { clickSlot, rangeFrom, slotCount, slotStatus, type SlotSelection } from "@/lib/booking/slots";
import type { Availability, Booking, GridRoom } from "@/lib/types/booking";
import { formatTime } from "@/lib/types/pipeline";
import { cn } from "@/lib/utils";

type Props = {
  grid: Availability;
  /** size letter of each room type, from roomSizes */
  sizes: Map<number, RoomSize>;
  bookings: Booking[];
  selection: SlotSelection | null;
  onSelect: (selection: SlotSelection | null) => void;
  openedId: number | null;
  onOpen: (booking: Booking) => void;
};

const SLOT_MS = 30 * 60 * 1000;

/** How a booking looks on the board: walk-ins and checked-in customers are "arrived". */
export function blockKind(b: Booking): "pending" | "confirmed" | "arrived" | "locked" | "done" {
  if (b.kind === "BLOCK") return "locked";
  if (b.kind === "WALK_IN" || b.checkedInAt != null) return "arrived";
  if (b.status === "PENDING") return "pending";
  return b.status === "COMPLETED" ? "done" : "confirmed";
}

export const BLOCK_CLASS = {
  pending: "border-dashed border-amber-500 bg-warning-soft text-amber-900",
  confirmed: "border-tool bg-tool text-tool-foreground",
  arrived: "border-emerald-300 bg-success-soft text-emerald-950",
  locked: "border-zinc-300 bg-[repeating-linear-gradient(135deg,#f4f4f5_0_6px,#e4e4e7_6px_8px)] text-zinc-700",
  done: "border-zinc-200 bg-muted text-zinc-600",
} as const;

const LEGEND: [string, string][] = [
  ["bg-card", "Trống"],
  [BLOCK_CLASS.pending, "Chờ xác nhận"],
  [BLOCK_CLASS.confirmed, "Đã xác nhận"],
  [BLOCK_CLASS.arrived, "Khách tại quán"],
  [BLOCK_CLASS.locked, "Khóa giờ"],
  ["border-primary bg-primary", "Đang chọn"],
  ["bg-muted", "Đã qua / Ngoài giờ"],
];

export const who = (b: Booking) => b.customerName ?? (b.kind === "BLOCK" ? "Khóa giờ" : "Khách tại quán");

/** A pointer event that started on a booking block rather than on free time. */
const onBooking = (e: React.SyntheticEvent) => (e.target as Element).closest("button") != null;

/**
 * Owner's day in the customer's grid: one row per room, one column per 30 minutes, bookings as blocks placed by
 * time on top of the cells. Drag (or tap the first then the last half hour) on free
 * time to select it.
 */
export default function ScheduleBoard({ grid, sizes, bookings, selection, onSelect, openedId, onOpen }: Props) {
  const count = slotCount(grid);
  const slots = Array.from({ length: count }, (_, i) => i);
  const from = Date.parse(grid.columns[0]);
  const span = count * SLOT_MS;
  const pct = (t: number) => ((t - from) / span) * 100;
  const drag = useRef<{ room: GridRoom; anchor: number } | null>(null);

  function slotAt(e: React.PointerEvent | React.MouseEvent) {
    const rect = (e.currentTarget as HTMLElement).getBoundingClientRect();
    return Math.min(count - 1, Math.max(0, Math.floor(((e.clientX - rect.left) / rect.width) * count)));
  }

  function down(e: React.PointerEvent, room: GridRoom) {
    if (onBooking(e) || e.pointerType !== "mouse") return;
    const i = slotAt(e);
    if (slotStatus(room, i) !== "FREE") return;
    const next = clickSlot(selection, room, i);
    onSelect(next);
    drag.current = next ? { room, anchor: next.from === next.to ? i : next.from === i ? next.to : next.from } : null;
    const up = () => {
      drag.current = null;
      window.removeEventListener("pointerup", up);
    };
    window.addEventListener("pointerup", up);
  }

  function move(e: React.PointerEvent, room: GridRoom) {
    const d = drag.current;
    if (!d || d.room.id !== room.id) return;
    const range = rangeFrom(room, d.anchor, slotAt(e));
    if (range) onSelect(range);
  }

  function tap(e: React.MouseEvent, room: GridRoom) {
    // touch: one tap per end (mouse already selected on pointerdown)
    if (onBooking(e) || (e.nativeEvent as PointerEvent).pointerType === "mouse") return;
    const i = slotAt(e);
    if (slotStatus(room, i) === "FREE") onSelect(clickSlot(selection, room, i));
  }

  return (
    <TimeTable grid={grid}>
      {grid.rooms.map((room) => {
        const mine = selection?.roomId === room.id ? selection : null;
        return (
          <TimeRow key={room.id} label={roomLabel(room, sizes)}>
            <td colSpan={count} className="p-0">
              <div
                role="presentation"
                onPointerDown={(e) => down(e, room)}
                onPointerMove={(e) => move(e, room)}
                onClick={(e) => tap(e, room)}
                className={cn("relative grid cursor-cell select-none", ROW_HEIGHT)}
                style={{ gridTemplateColumns: `repeat(${count}, minmax(0, 1fr))` }}
              >
                {slots.map((i) => {
                  const status = slotStatus(room, i);
                  const selected = mine != null && i >= mine.from && i <= mine.to;
                  return (
                    <span
                      key={i}
                      aria-hidden
                      className={cn(
                        "border-r border-divider transition-colors",
                        status === "CLOSED" || status === "PAST"
                          ? "bg-muted"
                          : status === "BUSY"
                            ? HATCHED
                            : selected
                              ? "bg-primary hover:bg-primary-hover"
                              : "hover:bg-accent",
                      )}
                    />
                  );
                })}
                {bookings
                  .filter((b) => b.roomId === room.id && b.status !== "CANCELLED")
                  .map((b) => {
                    const start = Math.max(Date.parse(b.start), from);
                    const end = Math.min(Date.parse(b.end), from + span);
                    if (end <= start) return null;
                    return (
                      <button
                        key={b.id}
                        type="button"
                        onClick={() => onOpen(b)}
                        aria-label={`${room.name}, ${formatTime(b.start)}–${formatTime(b.end)}: ${who(b)}`}
                        className={cn(
                          "absolute inset-y-1.5 flex cursor-pointer items-center gap-2 overflow-hidden rounded-[10px] border px-2.5 py-1.5 text-left text-xs leading-[15px] outline-none focus-visible:ring-2 focus-visible:ring-ring",
                          BLOCK_CLASS[blockKind(b)],
                          openedId === b.id && "z-[2] shadow-[0_0_0_2px_#fff,0_0_0_4px_var(--primary)]",
                        )}
                        style={{ left: `calc(${pct(start)}% + 3px)`, width: `calc(${pct(from + (end - start))}% - 6px)` }}
                      >
                        {/* the initials only where the name still fits next to them (2 hours and more) */}
                        {b.kind !== "BLOCK" && end - start >= 2 * 3600_000 && (
                          <span
                            aria-hidden
                            className={cn(
                              "flex size-[26px] shrink-0 items-center justify-center rounded-full text-[10px] font-bold",
                              blockKind(b) === "confirmed" ? "bg-white/20" : "bg-white/70",
                            )}
                          >
                            {initials(who(b))}
                          </span>
                        )}
                        <span className="flex min-w-0 flex-col">
                          <b className="truncate font-semibold">{who(b)}</b>
                          <span className="truncate tabular-nums opacity-85">
                            {formatTime(b.start)}–{formatTime(b.end)}
                          </span>
                        </span>
                      </button>
                    );
                  })}
              </div>
            </td>
          </TimeRow>
        );
      })}
    </TimeTable>
  );
}

/** Colour legend of the board, then what each size letter in the room names means. */
export function BoardLegend({ sizes }: { sizes: Map<number, RoomSize> }) {
  return <TimeLegend items={LEGEND} sizes={sizes} />;
}
