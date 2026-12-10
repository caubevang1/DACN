/**
 * Size letters of a venue's room types (S, M, L…), from the smallest to the largest capacity. Room type names are
 * free text ("Couple box", "S-Box"), so the letter is only a short label explained by the grid's legend.
 */
import type { GridRoom } from "@/lib/types/booking";

const CODES = ["S", "M", "L", "XL", "XXL"];

export type RoomSize = { code: string; name: string; minCapacity: number; maxCapacity: number };

/** Size of each room type, keyed by room type id, in size order. */
export function roomSizes(rooms: GridRoom[]): Map<number, RoomSize> {
  const types = new Map<number, GridRoom>();
  for (const r of rooms) if (!types.has(r.roomTypeId)) types.set(r.roomTypeId, r);
  const sorted = [...types.values()].sort(
    (a, b) => a.maxCapacity - b.maxCapacity || a.minCapacity - b.minCapacity || a.roomType.localeCompare(b.roomType, "vi"),
  );
  return new Map(
    sorted.map((r, i) => [
      r.roomTypeId,
      { code: CODES[i] ?? String(i + 1), name: r.roomType, minCapacity: r.minCapacity, maxCapacity: r.maxCapacity },
    ]),
  );
}

/** "Phòng 1 (S)" */
export function roomLabel(room: GridRoom, sizes: Map<number, RoomSize>): string {
  const size = sizes.get(room.roomTypeId);
  return size ? `${room.name} (${size.code})` : room.name;
}
