import type { OpeningHour } from "@/lib/types/venue";

export const TIME_ZONE = "Asia/Ho_Chi_Minh";

const WEEKDAY_SHORT = ["", "T2", "T3", "T4", "T5", "T6", "T7", "CN"];
const WEEKDAY_LONG = ["", "Thứ 2", "Thứ 3", "Thứ 4", "Thứ 5", "Thứ 6", "Thứ 7", "Chủ nhật"];

export function weekdayLong(day: number): string {
  return WEEKDAY_LONG[day] ?? "";
}

/** Address on one line; the ward and the city are added only when the address does not name them already. */
export function fullAddress({ address, ward }: { address: string | null; ward: string | null }): string {
  return [ward, "Hà Nội"].reduce<string>((line, part) => {
    if (!part || line.toLocaleLowerCase("vi").includes(part.toLocaleLowerCase("vi"))) return line;
    return line ? `${line}, ${part}` : part;
  }, address ?? "");
}

/** 35000 -> "35k" ; 102500 -> "102,5k" */
export function formatPrice(vnd: number): string {
  const k = vnd / 1000;
  return `${Number.isInteger(k) ? k : k.toLocaleString("vi-VN", { maximumFractionDigits: 1 })}k`;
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
  const day = iso.length <= 10 ? iso : new Date(iso).toLocaleDateString("en-CA", { timeZone: TIME_ZONE }); // en-CA: yyyy-MM-dd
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

/** UNKNOWN: nobody has entered the venue's hours yet, which is not the same as being closed. */
export type OpenState = "OPEN" | "CLOSED" | "UNKNOWN";

export const NO_HOURS_LABEL = "Chưa có giờ mở cửa";

/** State of a search result; the API looks a full week ahead, so no next opening means no hours at all. */
export function openState(v: { openNow: boolean; opensAt: string | null }): OpenState {
  if (v.openNow) return "OPEN";
  return v.opensAt ? "CLOSED" : "UNKNOWN";
}

/** Opening hours of one day for display: "09:00 – 02:00", "Mở 24 giờ", "Đóng cửa", or NO_HOURS_LABEL when the week is empty. */
export function hoursOfDay(hours: OpeningHour[], weekday: number): string {
  if (hours.length === 0) return NO_HOURS_LABEL;
  const rows = hours.filter((h) => h.weekday === weekday);
  if (rows.length === 0) return "Đóng cửa";
  return rows.map((h) => (h.open.startsWith("00:00") && h.close.startsWith("00:00") ? "Mở 24 giờ" : formatTimeRange(h.open, h.close))).join(", ");
}

/** Collected automatically from the venue's fanpage (not confirmed by the venue). */
export function fromFanpage(channel: string | null | undefined): boolean {
  return channel === "APIFY" || channel === "GRAPH_API";
}

const vnd = new Intl.NumberFormat("vi-VN");

/** "110.000–170.000đ", or one price when both ends match. */
export function formatVndRange(from: number | null, to: number | null): string | null {
  if (from == null) return null;
  return to == null || to === from ? `${vnd.format(from)}đ` : `${vnd.format(from)}–${vnd.format(to)}đ`;
}

/** Closing time ("02:00") of the opening period covering this moment, or null when closed. */
export function closingTime(hours: OpeningHour[], weekday: number, minutes: number): string | null {
  const yesterday = weekday === 1 ? 7 : weekday - 1;
  const today = hours.find((h) => h.weekday === weekday && minutes >= toMinutes(h.open) && (h.overnight || minutes < toMinutes(h.close)));
  if (today) return hhmm(today.close);
  const lateNight = hours.find((h) => h.overnight && h.weekday === yesterday && minutes < toMinutes(h.close));
  return lateNight ? hhmm(lateNight.close) : null;
}

/** Lowest hourly price of a price list. */
export function lowestPrice(groups: { rules: { pricePerHour: number }[] }[]): number | null {
  const all = groups.flatMap((g) => g.rules.map((r) => r.pricePerHour));
  return all.length ? Math.min(...all) : null;
}

export const GOOGLE_DIRECTIONS = (lat: number, lng: number) => `https://www.google.com/maps/dir/?api=1&destination=${lat},${lng}`;

/** Who published a price list, as a short phrase ("Quán tự đăng"). */
export const PRICE_ORIGIN_LABEL: Record<"AI" | "OWNER" | "OWNER_CONFIRMED" | "ADMIN", string> = {
  OWNER: "Quán tự đăng",
  OWNER_CONFIRMED: "Quán đã xác nhận",
  ADMIN: "Quản trị viên",
  AI: "AI đọc từ nguồn",
};

/** "đến 02:00" while open, "mở lúc 14:00" / "mở lúc 09:00 mai" / "mở lúc 09:00 T2" while closed; from the API's closesAt/opensAt. */
export function openLine(v: { openNow: boolean; closesAt: string | null; opensAt: string | null }, today: string): string | null {
  if (v.openNow) return v.closesAt ? `đến ${hhmm(v.closesAt)}` : null;
  if (!v.opensAt) return null;
  const day = v.opensAt.slice(0, 10);
  const time = v.opensAt.slice(11, 16);
  if (day === today) return `mở lúc ${time}`;
  const d = new Date(`${day}T00:00:00Z`);
  const tomorrow = new Date(`${today}T00:00:00Z`);
  tomorrow.setUTCDate(tomorrow.getUTCDate() + 1);
  if (d.getTime() === tomorrow.getTime()) return `mở lúc ${time} mai`;
  return `mở lúc ${time} ${WEEKDAY_SHORT[d.getUTCDay() === 0 ? 7 : d.getUTCDay()]}`;
}

/** "120.000đ" */
export function formatVnd(amount: number): string {
  return `${vnd.format(amount)}đ`;
}
