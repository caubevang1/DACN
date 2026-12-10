"use client";

import { useSyncExternalStore } from "react";
import { hanoiNow } from "@/lib/venue/format";

function subscribe(callback: () => void) {
  const id = setInterval(callback, 60_000);
  return () => clearInterval(id);
}

function minuteKey() {
  const { weekday, minutes } = hanoiNow();
  return weekday * 10_000 + minutes;
}

/**
 * Weekday (1–7) and minute of day in Hanoi, updated every minute. Null on the server: cached pages must not
 * bake in the time they were rendered.
 */
export function useHanoiNow(): { weekday: number; minutes: number } | null {
  const key = useSyncExternalStore(subscribe, minuteKey, () => null);
  return key == null ? null : { weekday: Math.floor(key / 10_000), minutes: key % 10_000 };
}
