import { TIME_ZONE, formatDate } from "@/lib/venue/format";

const dayOf = (t: number) => new Date(t).toLocaleDateString("en-CA", { timeZone: TIME_ZONE });

/** "vừa xong", "5 phút trước", "2 giờ trước", "Hôm qua", "3 ngày trước", then the date ("03/12/2026"). */
export function relativeTime(iso: string, now = Date.now()): string {
  const t = Date.parse(iso);
  const minutes = Math.floor((now - t) / 60_000);
  if (minutes < 1) return "vừa xong";
  if (minutes < 60) return `${minutes} phút trước`;
  const sameDay = dayOf(t) === dayOf(now);
  if (sameDay) return `${Math.floor(minutes / 60)} giờ trước`;
  if (dayOf(t) === dayOf(now - 86_400_000)) return "Hôm qua";
  const days = Math.round((Date.parse(dayOf(now)) - Date.parse(dayOf(t))) / 86_400_000);
  return days < 7 ? `${days} ngày trước` : formatDate(iso);
}
