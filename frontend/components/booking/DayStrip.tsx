"use client";

import { CalendarDays } from "lucide-react";
import { useState } from "react";
import { Calendar } from "@/components/ui/calendar";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { addDays, dayLabel } from "@/lib/types/booking";
import { cn } from "@/lib/utils";

type Props = {
  today: string;
  value: string;
  onChange: (day: string) => void;
  /** last bookable day */
  lastDay: string;
  /** weekday (1–7) without opening hours: dimmed and struck through */
  isClosed: (day: string) => boolean;
};

const STRIP = 7;

const local = (day: string) => new Date(`${day}T00:00:00`);
const toDay = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;

const chip =
  "inline-flex h-11 shrink-0 cursor-pointer items-center rounded-xl border border-border-soft px-[18px] text-[15px] font-medium tabular-nums whitespace-nowrap transition-colors outline-none hover:border-foreground focus-visible:ring-2 focus-visible:ring-ring max-md:h-10 max-md:px-3.5 max-md:text-sm";

/** The next seven days as chips ("Hôm nay · T7, 12/12"), plus a calendar for later days. */
export default function DayStrip({ today, value, onChange, lastDay, isClosed }: Props) {
  const [open, setOpen] = useState(false);
  const days = Array.from({ length: STRIP }, (_, i) => addDays(today, i));
  // a day picked in the calendar gets its own chip so the choice stays visible
  if (!days.includes(value)) days.push(value);

  return (
    <div className="flex items-center gap-2 overflow-x-auto pb-1 [scrollbar-width:none] md:flex-wrap">
      {days.map((d) => {
        const on = d === value;
        const closed = isClosed(d);
        const text = d === today ? `Hôm nay · ${dayLabel(d)}` : dayLabel(d);
        return (
          <button
            key={d}
            type="button"
            onClick={() => onChange(d)}
            aria-pressed={on}
            aria-label={closed ? `${text}, quán nghỉ` : text}
            className={cn(
              chip,
              on ? "border-primary bg-primary font-semibold text-primary-foreground hover:border-primary" : "bg-card",
              !on && closed && "text-zinc-400 line-through",
            )}
          >
            {text}
          </button>
        );
      })}
      <Popover open={open} onOpenChange={setOpen}>
        <PopoverTrigger asChild>
          <button type="button" className={cn(chip, "gap-2 bg-card")}>
            <CalendarDays className="size-4" aria-hidden />
            Ngày khác
          </button>
        </PopoverTrigger>
        <PopoverContent className="w-auto p-0" align="end">
          <Calendar
            mode="single"
            selected={local(value)}
            defaultMonth={local(value)}
            disabled={[{ before: local(today) }, { after: local(lastDay) }]}
            modifiers={{ closed: (d) => isClosed(toDay(d)) }}
            modifiersClassNames={{ closed: "text-zinc-400 line-through" }}
            onSelect={(d) => {
              if (d) onChange(toDay(d));
              setOpen(false);
            }}
          />
        </PopoverContent>
      </Popover>
    </div>
  );
}
