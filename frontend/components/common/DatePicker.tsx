"use client";

import { CalendarDays, ChevronDown } from "lucide-react";
import { useState } from "react";
import { Calendar } from "@/components/ui/calendar";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { cn } from "@/lib/utils";

type Props = {
  /** YYYY-MM-DD, or "" for none */
  value: string;
  onChange: (day: string) => void;
  /** text for the chosen day ("Hôm nay", "T5, 10/12") */
  format: (day: string) => string;
  placeholder?: string;
  /** earliest selectable day (YYYY-MM-DD) */
  from?: string;
  to?: string;
  /** days shown struck through (still selectable), such as the venue's closed days */
  isClosed?: (day: string) => boolean;
  id?: string;
  className?: string;
  disabled?: boolean;
  "aria-label"?: string;
};

const toDate = (day: string) => new Date(`${day}T00:00:00`);
const toDay = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;

/** Select-looking button that opens a month calendar. Days are plain calendar dates, no time zone. */
export function DatePicker({ value, onChange, format, placeholder = "Chọn ngày", from, to, isClosed, id, className, disabled, ...rest }: Props) {
  const [open, setOpen] = useState(false);
  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger
        id={id}
        disabled={disabled}
        aria-label={rest["aria-label"]}
        className={cn(
          "flex h-11 w-full min-w-0 cursor-pointer items-center justify-between gap-2 rounded-field border border-border-input bg-card px-3.5 text-sm tabular-nums outline-none hover:border-foreground focus-visible:border-foreground focus-visible:ring-1 focus-visible:ring-foreground disabled:cursor-not-allowed disabled:border-border-soft disabled:bg-muted disabled:text-muted-foreground",
          className,
        )}
      >
        <span className={cn("flex items-center gap-2 truncate", !value && "text-muted-foreground")}>
          <CalendarDays className="size-4 shrink-0 text-muted-foreground" aria-hidden />
          {value ? format(value) : placeholder}
        </span>
        <ChevronDown className="size-4 shrink-0 text-muted-foreground" aria-hidden />
      </PopoverTrigger>
      <PopoverContent className="w-auto p-0" align="start">
        <Calendar
          mode="single"
          selected={value ? toDate(value) : undefined}
          defaultMonth={value ? toDate(value) : from ? toDate(from) : undefined}
          disabled={[...(from ? [{ before: toDate(from) }] : []), ...(to ? [{ after: toDate(to) }] : [])]}
          modifiers={isClosed ? { closed: (d) => isClosed(toDay(d)) } : undefined}
          modifiersClassNames={{ closed: "text-zinc-400 line-through" }}
          onSelect={(d) => {
            onChange(d ? toDay(d) : "");
            setOpen(false);
          }}
        />
      </PopoverContent>
    </Popover>
  );
}
