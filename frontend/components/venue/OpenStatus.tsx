"use client";

import { useSyncExternalStore } from "react";
import type { OpeningHour } from "@/lib/types/venue";
import { hanoiNow, isOpenAt } from "@/lib/venue/format";

/** Updates every minute. Renders nothing on the server (cached pages do not know the current time). */
function subscribe(callback: () => void) {
  const id = setInterval(callback, 60_000);
  return () => clearInterval(id);
}

function currentMinuteKey() {
  const { weekday, minutes } = hanoiNow();
  return weekday * 10_000 + minutes;
}

export default function OpenStatus({ hours, closed }: { hours: OpeningHour[]; closed?: boolean }) {
  const key = useSyncExternalStore(subscribe, currentMinuteKey, () => null);
  if (closed) {
    return <Badge tone="muted">Đã ngừng hoạt động</Badge>;
  }
  if (key == null) return null;
  const open = isOpenAt(hours, Math.floor(key / 10_000), key % 10_000);
  return open ? <Badge tone="open">Đang mở cửa</Badge> : <Badge tone="muted">Đang đóng cửa</Badge>;
}

function Badge({ tone, children }: { tone: "open" | "muted"; children: React.ReactNode }) {
  return (
    <span
      className={`rounded-full px-2.5 py-0.5 text-sm font-medium ${
        tone === "open"
          ? "bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300"
          : "bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-400"
      }`}
    >
      {children}
    </span>
  );
}
