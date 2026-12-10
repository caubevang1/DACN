/**
 * The customer's booking grid in 30-minute slots (the API's step). The availability API sends hour columns
 * split in halves; slot i is half i % 2 of column i / 2. Pure helpers, no React.
 */
import type { Availability, GridRoom, HalfStatus } from "@/lib/types/booking";

export const SLOT_MINUTES = 30;
const SLOT_MS = SLOT_MINUTES * 60 * 1000;

/** Selected slots of one room, from..to inclusive. */
export type SlotSelection = { roomId: number; from: number; to: number };

export function slotCount(grid: Availability): number {
  return grid.columns.length * 2;
}

export function slotStatus(room: GridRoom, i: number): HalfStatus {
  return room.cells[Math.floor(i / 2)].halves[i % 2];
}

/** Hourly price during slot i, null when the price list does not cover it. */
export function slotPrice(room: GridRoom, i: number): number | null {
  return room.cells[Math.floor(i / 2)].prices[i % 2];
}

/** Start of slot i, epoch milliseconds. */
export function slotStart(grid: Availability, i: number): number {
  return Date.parse(grid.columns[Math.floor(i / 2)]) + (i % 2) * SLOT_MS;
}

export function selectionMinutes(s: SlotSelection): number {
  return (s.to - s.from + 1) * SLOT_MINUTES;
}

/** 90 -> "1 giờ 30 phút" */
export function durationLabel(minutes: number): string {
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return [h ? `${h} giờ` : "", m ? `${m} phút` : ""].filter(Boolean).join(" ");
}

/** Price of the selected slots from the grid's prices (the total the server puts on the booking is final). */
export function estimate(room: GridRoom, s: SlotSelection): number {
  let total = 0;
  for (let i = s.from; i <= s.to; i++) total += (slotPrice(room, i) ?? 0) / 2;
  return Math.round(total);
}

function allFree(room: GridRoom, lo: number, hi: number): boolean {
  for (let i = lo; i <= hi; i++) if (slotStatus(room, i) !== "FREE") return false;
  return true;
}

/** Range from an anchor slot to another one, or null when a taken slot lies between. */
export function rangeFrom(room: GridRoom, anchor: number, index: number): SlotSelection | null {
  const [lo, hi] = anchor <= index ? [anchor, index] : [index, anchor];
  return allFree(room, lo, hi) ? { roomId: room.id, from: lo, to: hi } : null;
}

/**
 * Click on a free slot. A single selected slot is an anchor: clicking another slot of the same room selects
 * everything between (when free), clicking it again clears it. Otherwise the click starts a new anchor.
 */
export function clickSlot(current: SlotSelection | null, room: GridRoom, index: number): SlotSelection | null {
  if (current && current.roomId === room.id && current.from === current.to) {
    if (index === current.from) return null;
    return rangeFrom(room, current.from, index) ?? { roomId: room.id, from: index, to: index };
  }
  return { roomId: room.id, from: index, to: index };
}

/** Most rooms in one request (the API's limit). */
export const MAX_ROOMS = 5;

/** Selections with the one of `roomId` replaced, or removed when `next` is null. */
export function withRoom(selections: SlotSelection[], roomId: number, next: SlotSelection | null): SlotSelection[] {
  const others = selections.filter((s) => s.roomId !== roomId);
  return next ? [...others, next] : others;
}

/**
 * Toggle of one free slot when every room keeps one range of consecutive slots. An unselected slot joins the
 * room's range (the free slots between are taken along), or starts a new range when a taken slot lies between.
 * A selected slot leaves it: an end slot shrinks the range, a slot inside cuts the range there.
 */
export function toggleSlot(selections: SlotSelection[], room: GridRoom, index: number): SlotSelection[] {
  const current = selections.find((s) => s.roomId === room.id);
  if (!current) return withRoom(selections, room.id, { roomId: room.id, from: index, to: index });
  if (index < current.from || index > current.to) {
    const joined = rangeFrom(room, Math.min(current.from, index), Math.max(current.to, index));
    return withRoom(selections, room.id, joined ?? { roomId: room.id, from: index, to: index });
  }
  if (current.from === current.to) return withRoom(selections, room.id, null);
  if (index === current.to) return withRoom(selections, room.id, { ...current, to: index - 1 });
  if (index === current.from) return withRoom(selections, room.id, { ...current, from: index + 1 });
  return withRoom(selections, room.id, { ...current, to: index - 1 });
}

/**
 * Half-hour starts ("19:30") from `fromMs` on where some room is free for a whole hour; for "Còn trống tối nay".
 */
export function freeStarts(grid: Availability, fromMs: number, limit: number): string[] {
  const out: string[] = [];
  const n = slotCount(grid);
  for (let i = 0; i + 1 < n && out.length < limit; i++) {
    const start = slotStart(grid, i);
    if (start < fromMs) continue;
    if (grid.rooms.some((r) => allFree(r, i, i + 1))) out.push(hanoiClock(start));
  }
  return out;
}

const clock = new Intl.DateTimeFormat("en-GB", { timeZone: "Asia/Ho_Chi_Minh", hour: "2-digit", minute: "2-digit", hour12: false });

function hanoiClock(ms: number): string {
  return clock.format(ms);
}

/** Slot that starts at "HH:mm" on the grid (the first one, so an evening time wins over the same time after midnight). */
export function slotAt(grid: Availability, time: string): number | null {
  const n = slotCount(grid);
  for (let i = 0; i < n; i++) if (hanoiClock(slotStart(grid, i)) === time) return i;
  return null;
}

/** First room of `roomTypeId` free for `length` slots from `from`, as a selection. */
export function freeRoom(grid: Availability, roomTypeId: number, from: number, length: number): SlotSelection | null {
  const to = from + length - 1;
  if (to >= slotCount(grid)) return null;
  const room = grid.rooms.find((r) => r.roomTypeId === roomTypeId && allFree(r, from, to));
  return room ? { roomId: room.id, from, to } : null;
}
