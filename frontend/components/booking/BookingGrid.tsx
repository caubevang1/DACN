"use client";

import type { Availability, Booking, GridCell, HalfStatus } from "@/lib/types/booking";
import { BOOKING_STATUS_LABEL, hourLabel } from "@/lib/types/booking";
import { formatPrice } from "@/lib/venue/format";

/** Selected hours of one room: column indexes from..to, inclusive. */
export type GridSelection = { roomId: number; from: number; to: number };

type Props = {
  grid: Availability;
  selection: GridSelection | null;
  /** Without it the grid is read-only. */
  onSelect?: (selection: GridSelection | null) => void;
  /** Owner mode: bookings drawn over the grid, clickable. */
  bookings?: Booking[];
  onBookingClick?: (booking: Booking) => void;
};

const HALF_MS = 30 * 60 * 1000;

/**
 * Booking grid: one row per room, one column per hour. A customer picks consecutive free hours of one room;
 * the owner also sees every booking on it.
 */
export default function BookingGrid({ grid, selection, onSelect, bookings, onBookingClick }: Props) {
  const owner = bookings !== undefined;
  const byHalf = owner ? indexBookings(grid, bookings) : new Map<string, Booking>();

  function click(roomId: number, index: number) {
    if (!onSelect) return;
    const row = grid.rooms.find((r) => r.id === roomId);
    if (!row || row.cells[index].status !== "FREE") return;
    onSelect(nextSelection(selection, roomId, index, row.cells));
  }

  return (
    <div className="flex flex-col gap-3">
      <div className="overflow-x-auto rounded-xl border border-zinc-200 dark:border-zinc-800">
        <table className="border-separate border-spacing-0 text-xs">
          <thead>
            <tr>
              <th className="sticky left-0 z-10 min-w-28 border-b border-r border-zinc-200 bg-white px-3 py-2 text-left font-medium dark:border-zinc-800 dark:bg-zinc-950">
                Phòng
              </th>
              {grid.columns.map((c, i) => (
                <th
                  key={c}
                  scope="col"
                  className="min-w-14 border-b border-zinc-200 px-1 py-2 text-center font-medium text-zinc-600 dark:border-zinc-800 dark:text-zinc-400"
                >
                  {hourLabel(c)}–{hourLabel(grid.columns[i + 1] ?? new Date(Date.parse(c) + 2 * HALF_MS).toISOString())}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {grid.rooms.map((room) => (
              <tr key={room.id}>
                <th
                  scope="row"
                  className="sticky left-0 z-10 border-b border-r border-zinc-200 bg-white px-3 py-1.5 text-left font-normal dark:border-zinc-800 dark:bg-zinc-950"
                >
                  <span className="block font-medium">{room.name}</span>
                  <span className="block text-zinc-500">
                    {room.roomType} · {room.minCapacity}–{room.maxCapacity} người
                  </span>
                </th>
                {room.cells.map((cell, i) => {
                  const selected = selection?.roomId === room.id && i >= selection.from && i <= selection.to;
                  const label = `${room.name}, ${hourLabel(grid.columns[i])}: ${cellText(cell)}`;
                  return (
                    <td key={grid.columns[i]} className="h-12 border-b border-zinc-100 p-0.5 dark:border-zinc-900">
                      {owner ? (
                        <OwnerCell
                          label={`${room.name}, ${hourLabel(grid.columns[i])}`}
                          cell={cell}
                          halves={[0, 1].map((h) => byHalf.get(`${room.id}:${i}:${h}`))}
                          selected={selected}
                          onFree={() => click(room.id, i)}
                          onBooking={onBookingClick}
                        />
                      ) : (
                        <button
                          type="button"
                          aria-label={label}
                          aria-pressed={selected}
                          disabled={cell.status !== "FREE" || !onSelect}
                          onClick={() => click(room.id, i)}
                          className="flex h-full w-full overflow-hidden rounded-md text-[11px] disabled:cursor-not-allowed"
                        >
                          {cell.status === "FREE" ? (
                            <span
                              className={`flex h-full w-full items-center justify-center rounded-md border ${
                                selected
                                  ? "border-emerald-600 bg-emerald-600 font-semibold text-white"
                                  : "border-emerald-200 bg-emerald-50 text-emerald-800 hover:bg-emerald-100 dark:border-emerald-900 dark:bg-emerald-950/40 dark:text-emerald-300"
                              }`}
                            >
                              {cell.pricePerHour != null ? formatPrice(cell.pricePerHour) : "Trống"}
                            </span>
                          ) : (
                            cell.halves.map((h, k) => <span key={k} className={`h-full w-1/2 ${HALF_CLASS[h]}`} />)
                          )}
                        </button>
                      )}
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <Legend owner={owner} />
    </div>
  );
}

const HALF_CLASS: Record<HalfStatus, string> = {
  FREE: "bg-emerald-50 dark:bg-emerald-950/40",
  BUSY: "bg-rose-200 dark:bg-rose-900/60",
  CLOSED: "bg-zinc-100 dark:bg-zinc-900",
  PAST: "bg-zinc-50 dark:bg-zinc-900/50",
};

function cellText(cell: GridCell): string {
  switch (cell.status) {
    case "FREE":
      return cell.pricePerHour != null ? `trống, ${formatPrice(cell.pricePerHour)} một giờ` : "trống";
    case "BUSY":
      return "đã có người đặt";
    case "PARTIAL":
      return "chỉ trống một nửa giờ";
    case "CLOSED":
      return "quán không phục vụ";
    default:
      return "đã qua";
  }
}

const BOOKING_CLASS: Record<string, string> = {
  PENDING: "bg-amber-300 text-amber-950 dark:bg-amber-700 dark:text-amber-50",
  CONFIRMED: "bg-sky-400 text-sky-950 dark:bg-sky-700 dark:text-sky-50",
  COMPLETED: "bg-zinc-300 text-zinc-700 dark:bg-zinc-700 dark:text-zinc-200",
  WALK_IN: "bg-violet-300 text-violet-950 dark:bg-violet-700 dark:text-violet-50",
  BLOCK: "bg-zinc-500 text-white dark:bg-zinc-600",
};

function bookingClass(b: Booking): string {
  if (b.kind === "BLOCK") return BOOKING_CLASS.BLOCK;
  if (b.kind === "WALK_IN" && b.status === "CONFIRMED") return BOOKING_CLASS.WALK_IN;
  return BOOKING_CLASS[b.status] ?? BOOKING_CLASS.COMPLETED;
}

function OwnerCell({
  label,
  cell,
  halves,
  selected,
  onFree,
  onBooking,
}: {
  label: string;
  cell: GridCell;
  halves: (Booking | undefined)[];
  selected: boolean;
  onFree: () => void;
  onBooking?: (b: Booking) => void;
}) {
  if (cell.status === "FREE" && !halves[0] && !halves[1]) {
    return (
      <button
        type="button"
        onClick={onFree}
        aria-label={`${label}: trống`}
        aria-pressed={selected}
        className={`h-full w-full rounded-md border text-[11px] ${
          selected
            ? "border-violet-600 bg-violet-600 text-white"
            : "border-dashed border-zinc-200 text-transparent hover:border-violet-400 hover:text-violet-600 dark:border-zinc-800"
        }`}
      >
        +
      </button>
    );
  }
  return (
    <div className="flex h-full w-full overflow-hidden rounded-md">
      {[0, 1].map((h) => {
        const b = halves[h];
        if (!b) return <span key={h} className={`h-full w-1/2 ${HALF_CLASS[cell.halves[h]]}`} />;
        const who = b.customerName ?? (b.kind === "BLOCK" ? "Khóa giờ" : "Khách tại quán");
        return (
          <button
            key={h}
            type="button"
            title={`${who} · ${b.roomName}`}
            aria-label={`${label}${h ? " (nửa sau)" : ""}: ${who}, ${BOOKING_STATUS_LABEL[b.status].toLowerCase()}`}
            onClick={() => onBooking?.(b)}
            className={`h-full w-1/2 ${bookingClass(b)}`}
          />
        );
      })}
    </div>
  );
}

/** booking per "roomId:column:half" */
function indexBookings(grid: Availability, bookings: Booking[]): Map<string, Booking> {
  const out = new Map<string, Booking>();
  for (const b of bookings) {
    const start = Date.parse(b.start);
    const end = Date.parse(b.end);
    grid.columns.forEach((c, i) => {
      for (const h of [0, 1]) {
        const t = Date.parse(c) + h * HALF_MS;
        if (t >= start && t < end) out.set(`${b.roomId}:${i}:${h}`, b);
      }
    });
  }
  return out;
}

/** Click on a free cell: start, extend by one hour at either end, shrink from an end, or start over. */
export function nextSelection(
  current: GridSelection | null,
  roomId: number,
  index: number,
  cells: GridCell[],
): GridSelection | null {
  if (!current || current.roomId !== roomId) return { roomId, from: index, to: index };
  if (index === current.from && index === current.to) return null;
  if (index === current.from) return { ...current, from: index + 1 };
  if (index === current.to) return { ...current, to: index - 1 };
  if (index > current.from && index < current.to) return { ...current, to: index };
  const [lo, hi] = index < current.from ? [index, current.to] : [current.from, index];
  for (let i = lo; i <= hi; i++) if (cells[i].status !== "FREE") return { roomId, from: index, to: index };
  return { roomId, from: lo, to: hi };
}

function Legend({ owner }: { owner: boolean }) {
  const items: [string, string][] = owner
    ? [
        ["border border-dashed border-zinc-300", "Trống (bấm để thêm khách tại quán / khóa giờ)"],
        [BOOKING_CLASS.PENDING, "Chờ xác nhận"],
        [BOOKING_CLASS.CONFIRMED, "Đã xác nhận"],
        [BOOKING_CLASS.WALK_IN, "Khách tại quán"],
        [BOOKING_CLASS.BLOCK, "Khóa giờ"],
        [HALF_CLASS.CLOSED, "Ngoài giờ mở cửa"],
      ]
    : [
        ["border border-emerald-200 bg-emerald-50", "Trống (giá mỗi giờ)"],
        ["bg-emerald-600", "Đang chọn"],
        [HALF_CLASS.BUSY, "Đã có người đặt"],
        [HALF_CLASS.CLOSED, "Ngoài giờ mở cửa / đã qua"],
      ];
  return (
    <ul className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-zinc-600 dark:text-zinc-400">
      {items.map(([cls, text]) => (
        <li key={text} className="flex items-center gap-1.5">
          <span className={`inline-block h-3 w-5 rounded ${cls}`} aria-hidden />
          {text}
        </li>
      ))}
    </ul>
  );
}
