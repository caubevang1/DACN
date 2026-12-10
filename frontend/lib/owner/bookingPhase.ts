import type { Booking } from "@/lib/types/booking";

/** Where a booking of today stands for the owner. */
export type Phase = "pending" | "upcoming" | "inVenue" | "done";

/** Check-in opens 30 minutes before the start (same rule as the backend). */
const CHECK_IN_EARLY_MS = 30 * 60 * 1000;

/** null: no longer relevant (expired hold, cancelled). */
export function phaseOf(b: Booking, now: number): Phase | null {
  if (b.status === "PENDING") return b.expiresAt != null && Date.parse(b.expiresAt) > now ? "pending" : null;
  if (b.status !== "CONFIRMED" && b.status !== "COMPLETED") return null;
  const start = Date.parse(b.start);
  const end = Date.parse(b.end);
  if (end <= now) return "done";
  if (start <= now && (b.checkedInAt != null || b.kind === "WALK_IN")) return "inVenue";
  if (b.checkedInAt != null) return "inVenue";
  return "upcoming";
}

/** The owner may mark the customer as arrived now. */
export function canCheckIn(b: Booking, now: number): boolean {
  return (
    b.status === "CONFIRMED" &&
    b.kind === "ONLINE" &&
    b.checkedInAt == null &&
    now >= Date.parse(b.start) - CHECK_IN_EARLY_MS &&
    now < Date.parse(b.end)
  );
}

/** Minutes left on a pending hold, at least 0. */
export function holdMinutesLeft(b: Booking, now: number): number {
  return b.expiresAt ? Math.max(0, Math.ceil((Date.parse(b.expiresAt) - now) / 60000)) : 0;
}
