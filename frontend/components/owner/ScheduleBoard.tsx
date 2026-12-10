"use client";

import { useRef } from "react";
import { initials } from "@/components/layout/UserMenu";
import { clickSlot, rangeFrom, slotCount, slotStatus, type SlotSelection } from "@/lib/booking/slots";
import type { Availability, Booking, GridRoom } from "@/lib/types/booking";
import { formatTime } from "@/lib/types/pipeline";
import { cn } from "@/lib/utils";

type Props = {
  grid: Availability;
  bookings: Booking[];
  selection: SlotSelection | null;
  onSelect: (selection: SlotSelection | null) => void;
  openedId: number | null;
  onOpen: (booking: Booking) => void;
  /** epoch ms, for the "now" line; 0 to hide it */
  now: number;
};

const SLOT_MS = 30 * 60 * 1000;
/** minimum width of one 30-minute slot before the board scrolls sideways */
const SLOT_PX = 22;
/** width of the room name column */
const LABEL_PX = 112;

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

export const BLOCK_LEGEND: [keyof typeof BLOCK_CLASS, string][] = [
  ["pending", "Chờ xác nhận"],
  ["confirmed", "Đã xác nhận"],
  ["arrived", "Khách tại quán"],
  ["locked", "Khóa giờ"],
];

export const who = (b: Booking) => b.customerName ?? (b.kind === "BLOCK" ? "Khóa giờ" : "Khách tại quán");

/**
 * Owner's day as a timeline: one lane per room, bookings as blocks placed by time, closed hours shaded and a
 * line at the current time. Drag (or click the first then the last half hour) on free time to select it.
 */
export default function ScheduleBoard({ grid, bookings, selection, onSelect, openedId, onOpen, now }: Props) {
  const count = slotCount(grid);
  const from = Date.parse(grid.columns[0]);
  const span = count * SLOT_MS;
  const pct = (t: number) => `${((t - from) / span) * 100}%`;
  const drag = useRef<{ room: GridRoom; anchor: number } | null>(null);

  function slotAt(e: React.PointerEvent | React.MouseEvent) {
    const rect = (e.currentTarget as HTMLElement).getBoundingClientRect();
    return Math.min(count - 1, Math.max(0, Math.floor(((e.clientX - rect.left) / rect.width) * count)));
  }

  function down(e: React.PointerEvent, room: GridRoom) {
    if (e.target !== e.currentTarget || e.pointerType !== "mouse") return;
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
    if (e.target !== e.currentTarget || (e.nativeEvent as PointerEvent).pointerType === "mouse") return;
    const i = slotAt(e);
    if (slotStatus(room, i) === "FREE") onSelect(clickSlot(selection, room, i));
  }

  const showNow = now >= from && now < from + span;

  return (
    <div className="overflow-x-auto">
      <div style={{ minWidth: LABEL_PX + count * SLOT_PX }}>
        <div className="flex h-8 items-end">
          <div className="shrink-0" style={{ width: LABEL_PX }} />
          <div className="grid flex-1" style={{ gridTemplateColumns: `repeat(${grid.columns.length}, minmax(0, 1fr))` }}>
            {grid.columns.map((c) => (
              <span key={c} className="pb-1 text-xs text-text-secondary tabular-nums">
                {formatTime(c)}
              </span>
            ))}
          </div>
        </div>
        <div className="relative">
          {grid.rooms.map((room) => (
            <div key={room.id} className="flex">
              <div className="flex shrink-0 flex-col justify-center pr-2" style={{ width: LABEL_PX }}>
                <b className="truncate text-sm font-semibold">{room.name}</b>
                <span className="truncate text-xs text-text-secondary">
                  {room.minCapacity}–{room.maxCapacity} người
                </span>
              </div>
              <div
                role="presentation"
                onPointerDown={(e) => down(e, room)}
                onPointerMove={(e) => move(e, room)}
                onClick={(e) => tap(e, room)}
                className="relative h-[60px] min-w-0 flex-1 cursor-cell border-b border-zinc-100"
                style={{
                  backgroundImage: "linear-gradient(90deg, #f4f4f5 1px, transparent 1px)",
                  backgroundSize: `calc(100% / ${grid.columns.length}) 100%`,
                }}
              >
                {closedRuns(room, count).map(([a, b]) => (
                  <span
                    key={a}
                    aria-hidden
                    className="pointer-events-none absolute inset-y-0 bg-zinc-100/80"
                    style={{ left: `${(a / count) * 100}%`, width: `${((b - a + 1) / count) * 100}%` }}
                  />
                ))}
                {selection?.roomId === room.id && (
                  <span
                    aria-hidden
                    className="pointer-events-none absolute inset-y-1.5 rounded-xl border-2 border-primary bg-primary/15"
                    style={{
                      left: `${(selection.from / count) * 100}%`,
                      width: `${((selection.to - selection.from + 1) / count) * 100}%`,
                    }}
                  />
                )}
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
                          "absolute inset-y-1.5 flex cursor-pointer items-center gap-2 overflow-hidden rounded-xl border px-2.5 py-1.5 text-left text-xs leading-[15px] outline-none focus-visible:ring-2 focus-visible:ring-ring",
                          BLOCK_CLASS[blockKind(b)],
                          openedId === b.id && "z-[2] shadow-[0_0_0_2px_#fff,0_0_0_4px_var(--primary)]",
                        )}
                        style={{ left: pct(start), width: pct(from + (end - start)) }}
                      >
                        {/* the initials only where the name still fits next to them (3 hours and more) */}
                        {b.kind !== "BLOCK" && end - start >= 3 * 3600_000 && (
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
            </div>
          ))}
          {showNow && (
            <div
              aria-hidden
              className="pointer-events-none absolute -top-1.5 bottom-0 w-0.5 bg-primary"
              style={{ left: `calc(${LABEL_PX}px + (100% - ${LABEL_PX}px) * ${(now - from) / span})` }}
            >
              <span className="absolute -top-5 -left-6 rounded-full bg-primary px-2 py-0.5 text-[11px] font-semibold text-primary-foreground tabular-nums">
                {formatTime(new Date(now).toISOString())}
              </span>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}

/** Runs of half hours the venue is closed or that are already past: [first, last] slot indexes. */
function closedRuns(room: GridRoom, count: number): [number, number][] {
  const runs: [number, number][] = [];
  for (let i = 0; i < count; i++) {
    const s = slotStatus(room, i);
    if (s !== "CLOSED" && s !== "PAST") continue;
    const last = runs.at(-1);
    if (last && last[1] === i - 1) last[1] = i;
    else runs.push([i, i]);
  }
  return runs;
}

export function BoardLegend() {
  return (
    <ul className="flex flex-wrap gap-x-5 gap-y-2 text-[13px] text-zinc-700">
      {BLOCK_LEGEND.map(([k, text]) => (
        <li key={k} className="flex items-center gap-1.5">
          <i className={cn("block size-3.5 rounded border", BLOCK_CLASS[k])} aria-hidden />
          {text}
        </li>
      ))}
    </ul>
  );
}
