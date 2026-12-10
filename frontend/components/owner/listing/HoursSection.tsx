"use client";

import { ArrowRight, Plus, X } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import type { HourView } from "@/lib/types/owner";
import { cn } from "@/lib/utils";
import { weekdayLong } from "@/lib/venue/format";

const WEEK = [1, 2, 3, 4, 5, 6, 7];
const NEW_RANGE = { open: "09:00", close: "23:00" };

/** how the server names a day in its problems: "Thứ 2", "Chủ nhật" */
const serverDay = (weekday: number) => (weekday === 7 ? "Chủ nhật" : `Thứ ${weekday + 1}`);
const ofDay = (p: string, weekday: number) => p.startsWith(`${serverDay(weekday)} `);

const kindOf = (r: HourView) => (r.open === "00:00" && r.close === "00:00" ? "24 giờ" : r.close <= r.open ? "qua đêm" : null);

type Props = {
  value: HourView[];
  onChange: (hours: HourView[]) => void;
  disabled: boolean;
  /** what the server refused in the last save */
  problems: string[];
};

/**
 * Weekly opening hours, several ranges a day allowed. A range belongs to the day it opens: "18:00 – 02:00" on
 * Friday runs into Saturday; 00:00 – 00:00 means open 24 hours. No range = closed that day.
 */
export function HoursSection({ value: rows, onChange, disabled, problems }: Props) {
  const set = (i: number, patch: Partial<HourView>) => onChange(rows.map((r, j) => (j === i ? { ...r, ...patch } : r)));

  function copyMonday() {
    const monday = rows.filter((r) => r.weekday === 1);
    onChange(WEEK.flatMap((d) => monday.map((r) => ({ ...r, weekday: d }))));
  }

  const setOpen = (weekday: number, open: boolean) =>
    onChange(open ? [...rows, { weekday, ...NEW_RANGE }] : rows.filter((r) => r.weekday !== weekday));

  return (
    <div className="flex flex-col gap-4">
      <ul>
        {WEEK.map((weekday) => {
          const label = weekdayLong(weekday);
          const dayRows = rows.map((r, i) => ({ r, i })).filter(({ r }) => r.weekday === weekday);
          const closed = dayRows.length === 0;
          const dayProblems = problems.filter((p) => ofDay(p, weekday));
          return (
            <li
              key={weekday}
              className="grid grid-cols-[1fr_auto] items-center gap-x-4 gap-y-2 border-b border-divider py-3.5 last:border-0 sm:grid-cols-[120px_1fr_auto]"
            >
              <b className="font-semibold">{label}</b>
              <Switch
                className="sm:order-last"
                checked={!closed}
                onCheckedChange={(c) => setOpen(weekday, c)}
                disabled={disabled}
                aria-label={`Mở cửa ${label}`}
              />
              <div className="col-span-2 flex flex-col gap-2 sm:col-span-1">
                {closed && <span className="text-text-secondary">Đóng cửa cả ngày</span>}
                {dayRows.map(({ r, i }) => {
                  const kind = kindOf(r);
                  const bad = dayProblems.length > 0;
                  return (
                    <span key={i} className="flex flex-wrap items-center gap-2.5">
                      <Input
                        type="time"
                        className="h-10 w-[112px] tabular-nums"
                        value={r.open}
                        onChange={(e) => set(i, { open: e.target.value })}
                        aria-label={`${label}: giờ mở`}
                        disabled={disabled}
                      />
                      <ArrowRight className="size-4 text-text-secondary" aria-hidden />
                      <Input
                        type="time"
                        className={cn("h-10 w-[112px] tabular-nums", bad && "border-destructive bg-destructive-soft")}
                        value={r.close}
                        onChange={(e) => set(i, { close: e.target.value })}
                        aria-label={`${label}: giờ đóng`}
                        aria-invalid={bad || undefined}
                        disabled={disabled}
                      />
                      {kind && <Badge variant="primary">{kind}</Badge>}
                      {dayRows.length > 1 && (
                        <Button
                          type="button"
                          variant="ghost"
                          size="icon-sm"
                          onClick={() => onChange(rows.filter((_, j) => j !== i))}
                          disabled={disabled}
                          aria-label={`Bỏ khung giờ ${r.open}–${r.close} ${label}`}
                        >
                          <X aria-hidden />
                        </Button>
                      )}
                    </span>
                  );
                })}
                {dayProblems.map((p) => (
                  <span key={p} className="text-sm text-destructive-foreground">
                    {p}
                  </span>
                ))}
                {!closed && (
                  <Button
                    type="button"
                    variant="link"
                    size="sm"
                    className="h-auto self-start px-0 font-medium text-text-secondary"
                    onClick={() => onChange([...rows, { weekday, ...NEW_RANGE }])}
                    disabled={disabled}
                    aria-label={`Thêm khung giờ ${label}`}
                  >
                    <Plus aria-hidden />
                    Thêm khung giờ
                  </Button>
                )}
              </div>
            </li>
          );
        })}
      </ul>
      {problems
        .filter((p) => !WEEK.some((d) => ofDay(p, d)))
        .map((p) => (
          <span key={p} className="text-sm text-destructive-foreground">
            {p}
          </span>
        ))}
      <Button type="button" variant="link" className="h-auto self-start px-0" onClick={copyMonday} disabled={disabled}>
        Áp dụng giờ thứ Hai cho cả tuần
      </Button>
    </div>
  );
}

/** One line for the side card: "09:00–02:00 · nghỉ thứ Tư · qua đêm". */
export function hoursSummary(rows: HourView[]): string {
  if (rows.length === 0) return "Chưa có giờ mở cửa";
  const closed = WEEK.filter((d) => !rows.some((r) => r.weekday === d)).map((d) => weekdayLong(d).toLowerCase());
  const ranges = [...new Set(rows.map((r) => `${r.open}–${r.close}`))];
  const parts = [ranges.length === 1 ? ranges[0] : `${ranges.length} khung giờ khác nhau`];
  if (closed.length > 0) parts.push(`nghỉ ${closed.join(", ")}`);
  if (rows.some((r) => kindOf(r) === "qua đêm")) parts.push("qua đêm");
  if (rows.some((r) => kindOf(r) === "24 giờ")) parts.push("có ngày mở 24 giờ");
  return parts.join(" · ");
}
