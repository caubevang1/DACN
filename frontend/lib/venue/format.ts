import type { OpeningHour } from "@/lib/types/venue";

export const TIME_ZONE = "Asia/Ho_Chi_Minh";

const WEEKDAY_SHORT = ["", "T2", "T3", "T4", "T5", "T6", "T7", "CN"];
const WEEKDAY_LONG = ["", "Thứ 2", "Thứ 3", "Thứ 4", "Thứ 5", "Thứ 6", "Thứ 7", "Chủ nhật"];

export function weekdayLong(day: number): string {
  return WEEKDAY_LONG[day] ?? "";
}

/** 35000 -> "35k" ; 102500 -> "102,5k" */
export function formatPrice(vnd: number): string {
  const k = vnd / 1000;
  return `${Number.isInteger(k) ? k : k.toLocaleString("vi-VN", { maximumFractionDigits: 1 })}k`;
}

export function formatPriceRange(from: number | null, to: number | null): string | null {
  if (from == null) return null;
  return from === to || to == null ? `${formatPrice(from)}/giờ` : `${formatPrice(from)} – ${formatPrice(to)}/giờ`;
}

/** "18:00:00" -> "18:00" */
export function hhmm(time: string): string {
  return time.slice(0, 5);
}

export function formatTimeRange(start: string, end: string): string {
  return `${hhmm(start)} – ${hhmm(end)}`;
}

/** [1,2,3,4] -> "T2 – T5"; [6,7] -> "T7, CN"; all 7 days -> "Cả tuần" */
export function formatDays(days: number[]): string {
  const sorted = [...days].sort((a, b) => a - b);
  if (sorted.length === 7) return "Cả tuần";
  const consecutive = sorted.every((d, i) => i === 0 || d === sorted[i - 1] + 1);
  if (consecutive && sorted.length > 2) return `${WEEKDAY_SHORT[sorted[0]]} – ${WEEKDAY_SHORT[sorted.at(-1)!]}`;
  return sorted.map((d) => WEEKDAY_SHORT[d]).join(", ");
}

/** "2026-12-05" -> "05/12/2026". Timestamps are converted to the Hanoi date first (Hanoi midnight is 17:00 UTC the day before). */
export function formatDate(iso: string): string {
  const day =
    iso.length <= 10 ? iso : new Date(iso).toLocaleDateString("en-CA", { timeZone: TIME_ZONE }); // en-CA: yyyy-MM-dd
  const [y, m, d] = day.split("-");
  return `${d}/${m}/${y}`;
}

export function formatDistance(m: number | null): string | null {
  if (m == null) return null;
  return m < 1000 ? `${m} m` : `${(m / 1000).toLocaleString("vi-VN", { maximumFractionDigits: 1 })} km`;
}

/** Weekday (1–7) and minute of day in Hanoi time. */
export function hanoiNow(date = new Date()): { weekday: number; minutes: number } {
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone: TIME_ZONE,
    weekday: "short",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  }).formatToParts(date);
  const get = (t: string) => parts.find((p) => p.type === t)?.value ?? "";
  const weekday = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].indexOf(get("weekday")) + 1;
  return { weekday, minutes: Number(get("hour")) * 60 + Number(get("minute")) };
}

function toMinutes(time: string): number {
  return Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5));
}

/** Same rule as venue_open_at in the database. */
export function isOpenAt(hours: OpeningHour[], weekday: number, minutes: number): boolean {
  const yesterday = weekday === 1 ? 7 : weekday - 1;
  return hours.some((h) => {
    const open = toMinutes(h.open);
    const close = toMinutes(h.close);
    if (h.weekday === weekday && minutes >= open && (h.overnight || minutes < close)) return true;
    return h.overnight && h.weekday === yesterday && minutes < close;
  });
}

/** Opening hours of one day for display: "09:00 – 02:00", "Mở 24 giờ", "Đóng cửa". */
export function hoursOfDay(hours: OpeningHour[], weekday: number): string {
  const rows = hours.filter((h) => h.weekday === weekday);
  if (rows.length === 0) return "Đóng cửa";
  return rows
    .map((h) => (h.open.startsWith("00:00") && h.close.startsWith("00:00") ? "Mở 24 giờ" : formatTimeRange(h.open, h.close)))
    .join(", ");
}

/** Collected automatically from the venue's fanpage (not confirmed by the venue). */
export function fromFanpage(channel: string | null | undefined): boolean {
  return channel === "APIFY" || channel === "GRAPH_API";
}
