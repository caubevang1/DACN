import { cn } from "@/lib/utils";

/** Small counter pill ("3") next to a link or tab. */
export function Count({ value, muted, className }: { value: number; muted?: boolean; className?: string }) {
  if (value <= 0) return null;
  return (
    <span
      className={cn(
        "inline-flex h-[18px] min-w-[18px] items-center justify-center rounded-full px-[5px] text-[11px] leading-none font-semibold tabular-nums",
        muted ? "bg-zinc-200 text-zinc-700" : "bg-primary text-primary-foreground",
        className,
      )}
    >
      {value > 99 ? "99+" : value}
    </span>
  );
}
