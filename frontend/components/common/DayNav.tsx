"use client";

import { ChevronLeft, ChevronRight } from "lucide-react";
import { DatePicker } from "@/components/common/DatePicker";
import { Button } from "@/components/ui/button";
import { addDays } from "@/lib/types/booking";
import { weekdayLong } from "@/lib/venue/format";
import { cn } from "@/lib/utils";

type Props = {
  /** YYYY-MM-DD */
  day: string;
  today: string;
  onChange: (day: string) => void;
  /** first and last day that can be picked */
  from?: string;
  to?: string;
  /** days the venue does not open: struck through in the calendar */
  isClosed?: (day: string) => boolean;
  /** the date is the page title, or a section heading under it */
  as?: "h1" | "h2";
  className?: string;
};

/** 1 = Monday … 7 = Sunday, for a plain YYYY-MM-DD day. */
const weekdayOf = (day: string) => new Date(`${day}T00:00:00Z`).getUTCDay() || 7;

/** One day at a time: previous / next, the date as a heading, a calendar for any other day and a way back to today. */
export function DayNav({ day, today, onChange, from, to, isClosed, as: Heading = "h1", className }: Props) {
  const [, month, date] = day.split("-").map(Number);
  return (
    <div className={cn("flex flex-wrap items-center gap-2", className)}>
      <Button
        variant="outline"
        size="icon"
        className="size-10 rounded-full"
        disabled={from != null && day <= from}
        onClick={() => onChange(addDays(day, -1))}
        aria-label="Ngày trước"
      >
        <ChevronLeft aria-hidden />
      </Button>
      <Heading className="text-[22px] leading-8 font-semibold tracking-[-0.01em] tabular-nums md:text-[26px]">
        {weekdayLong(weekdayOf(day))}, {date} tháng {month}
      </Heading>
      <Button
        variant="outline"
        size="icon"
        className="size-10 rounded-full"
        disabled={to != null && day >= to}
        onClick={() => onChange(addDays(day, 1))}
        aria-label="Ngày sau"
      >
        <ChevronRight aria-hidden />
      </Button>
      <DatePicker
        value={day}
        onChange={(d) => d && onChange(d)}
        format={() => "Chọn ngày"}
        from={from}
        to={to}
        isClosed={isClosed}
        className="ml-1 h-9 w-auto gap-2 rounded-full text-sm"
        aria-label="Chọn ngày"
      />
      {day !== today && (
        <Button variant="outline" className="h-9 rounded-full" onClick={() => onChange(today)}>
          Hôm nay
        </Button>
      )}
    </div>
  );
}
