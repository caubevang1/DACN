/** Booking grid, bookings and notification channels (backend: booking, notification). */

export type HalfStatus = "FREE" | "BUSY" | "CLOSED" | "PAST";
export type CellStatus = HalfStatus | "PARTIAL";

/** One hour of one room; halves = :00–:30 and :30–:00. */
export type GridCell = { status: CellStatus; halves: [HalfStatus, HalfStatus]; pricePerHour: number | null };

export type GridRoom = {
  id: number;
  name: string;
  roomTypeId: number;
  roomType: string;
  minCapacity: number;
  maxCapacity: number;
  cells: GridCell[];
};

export type Availability = {
  venueId: number;
  venueSlug: string;
  venueName: string;
  date: string;
  open: boolean;
  bookable: boolean;
  reason: string | null;
  minBookingMinutes: number;
  /** Start of each hour column (ISO with offset). */
  columns: string[];
  rooms: GridRoom[];
};

export type PriceLine = { from: string; to: string; pricePerHour: number; amount: number };
export type Quote = { total: number; lines: PriceLine[] };

export type BookingStatus = "PENDING" | "CONFIRMED" | "CANCELLED" | "COMPLETED";
export type BookingKind = "ONLINE" | "WALK_IN" | "BLOCK";
export type CancelReason = "CUSTOMER_CANCELLED" | "OWNER_REJECTED" | "OWNER_CANCELLED" | "EXPIRED";

export type Booking = {
  id: number;
  venueId: number;
  venueSlug: string;
  venueName: string;
  roomId: number;
  roomName: string;
  roomType: string;
  kind: BookingKind;
  start: string;
  end: string;
  status: BookingStatus;
  cancelReason: CancelReason | null;
  expiresAt: string | null;
  priceTotal: number | null;
  priceDetail: PriceLine[];
  customerName: string | null;
  contactPhone: string | null;
  createdAt: string;
};

export type Schedule = { grid: Availability; bookings: Booking[] };

export const BOOKING_STATUS_LABEL: Record<BookingStatus, string> = {
  PENDING: "Chờ quán xác nhận",
  CONFIRMED: "Đã xác nhận",
  CANCELLED: "Đã hủy",
  COMPLETED: "Đã hoàn thành",
};

export const CANCEL_REASON_LABEL: Record<CancelReason, string> = {
  CUSTOMER_CANCELLED: "Bạn đã hủy",
  OWNER_REJECTED: "Quán từ chối",
  OWNER_CANCELLED: "Quán đã hủy",
  EXPIRED: "Quán chưa xác nhận kịp, đơn tự hủy",
};

export const KIND_LABEL: Record<BookingKind, string> = {
  ONLINE: "Đặt trực tuyến",
  WALK_IN: "Khách tại quán",
  BLOCK: "Khóa giờ",
};

export type TelegramStatus = { configured: boolean; linked: boolean; botUsername: string | null };

/** "100.000đ" */
export function formatMoney(vnd: number | null): string {
  if (vnd == null) return "—";
  return `${new Intl.NumberFormat("vi-VN").format(vnd)}đ`;
}

/** "19h" from a column ISO time, in Hanoi time. */
export function hourLabel(iso: string): string {
  const h = new Intl.DateTimeFormat("vi-VN", { hour: "numeric", hourCycle: "h23", timeZone: "Asia/Ho_Chi_Minh" })
    .format(new Date(iso))
    .replace(/\D/g, "");
  return `${Number(h)}h`;
}

/** Today in Hanoi as YYYY-MM-DD. */
export function hanoiToday(): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Ho_Chi_Minh" }).format(new Date());
}

/** YYYY-MM-DD plus n days (calendar arithmetic, no time zone involved). */
export function addDays(day: string, n: number): string {
  const d = new Date(`${day}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

/** "T5, 10/12" */
export function dayLabel(day: string): string {
  const d = new Date(`${day}T00:00:00Z`);
  const weekday = d.getUTCDay() === 0 ? "CN" : `T${d.getUTCDay() + 1}`;
  return `${weekday}, ${String(d.getUTCDate()).padStart(2, "0")}/${String(d.getUTCMonth() + 1).padStart(2, "0")}`;
}
