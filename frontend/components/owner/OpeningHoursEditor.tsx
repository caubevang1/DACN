"use client";

import { useState } from "react";
import { FormMessage } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import type { HourView } from "@/lib/types/owner";

const DAYS = ["Thứ 2", "Thứ 3", "Thứ 4", "Thứ 5", "Thứ 6", "Thứ 7", "Chủ nhật"];
const cell = "rounded border border-zinc-300 bg-transparent px-2 py-1 text-sm dark:border-zinc-700";

/**
 * Weekly opening hours. A range belongs to the day it opens: "18:00 – 02:00" on Friday runs into Saturday;
 * 00:00 – 00:00 means open 24 hours. No range = closed that day.
 */
export default function OpeningHoursEditor({
  hours,
  onSave,
}: {
  hours: HourView[];
  onSave: (hours: HourView[]) => Promise<void>;
}) {
  const [rows, setRows] = useState<HourView[]>(hours);
  const [pending, setPending] = useState(false);
  const [message, setMessage] = useState<{ tone: "error" | "success"; text: string; problems?: string[] } | null>(null);

  const set = (i: number, patch: Partial<HourView>) => setRows(rows.map((r, j) => (j === i ? { ...r, ...patch } : r)));

  function copyMonday() {
    const monday = rows.filter((r) => r.weekday === 1);
    setRows([1, 2, 3, 4, 5, 6, 7].flatMap((d) => monday.map((r) => ({ ...r, weekday: d }))));
  }

  async function save() {
    setPending(true);
    setMessage(null);
    try {
      await onSave(rows);
      setMessage({ tone: "success", text: "Đã lưu giờ mở cửa." });
    } catch (err) {
      const problems = err instanceof ApiError ? ((err.body as { problems?: string[] } | undefined)?.problems ?? []) : [];
      setMessage({ tone: "error", text: err instanceof ApiError ? err.message : "Lưu thất bại", problems });
    } finally {
      setPending(false);
    }
  }

  return (
    <div className="flex flex-col gap-3">
      {message && (
        <FormMessage tone={message.tone}>
          {message.text}
          {message.problems && message.problems.length > 1 && (
            <span className="mt-1 block">{message.problems.slice(1).join("; ")}</span>
          )}
        </FormMessage>
      )}
      <ul className="flex flex-col gap-2 text-sm">
        {DAYS.map((label, d) => {
          const weekday = d + 1;
          const dayRows = rows.map((r, i) => ({ r, i })).filter(({ r }) => r.weekday === weekday);
          return (
            <li key={weekday} className="flex flex-wrap items-center gap-2">
              <span className="w-20 font-medium">{label}</span>
              {dayRows.length === 0 && <span className="text-zinc-500">Đóng cửa</span>}
              {dayRows.map(({ r, i }) => (
                <span key={i} className="flex items-center gap-1">
                  <input type="time" className={cell} value={r.open} onChange={(e) => set(i, { open: e.target.value })} aria-label={`${label} mở`} disabled={pending} />
                  –
                  <input type="time" className={cell} value={r.close} onChange={(e) => set(i, { close: e.target.value })} aria-label={`${label} đóng`} disabled={pending} />
                  {r.close <= r.open && !(r.open === "00:00" && r.close === "00:00") && <span className="text-xs text-zinc-500">(qua đêm)</span>}
                  {r.open === "00:00" && r.close === "00:00" && <span className="text-xs text-zinc-500">(24 giờ)</span>}
                  <button type="button" className="text-zinc-500 underline" onClick={() => setRows(rows.filter((_, j) => j !== i))} disabled={pending}>
                    Bỏ
                  </button>
                </span>
              ))}
              <button
                type="button"
                className="text-zinc-500 underline"
                onClick={() => setRows([...rows, { weekday, open: "09:00", close: "23:00" }])}
                disabled={pending}
              >
                + Khung giờ
              </button>
            </li>
          );
        })}
      </ul>
      <div className="flex flex-wrap items-center gap-3">
        <button type="button" onClick={save} disabled={pending} className="rounded-lg bg-zinc-900 px-4 py-2 text-sm font-semibold text-white disabled:opacity-60 dark:bg-zinc-100 dark:text-zinc-900">
          Lưu giờ mở cửa
        </button>
        <button type="button" onClick={copyMonday} disabled={pending} className="text-sm underline">
          Áp dụng giờ thứ 2 cho cả tuần
        </button>
        <span className="text-xs text-zinc-500">Giờ đóng nhỏ hơn giờ mở là mở qua đêm; 00:00 – 00:00 là mở 24 giờ.</span>
      </div>
    </div>
  );
}
