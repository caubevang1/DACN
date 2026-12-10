import { cn } from "@/lib/utils";

/** Small "nhờ AI" mark next to what the assistant understood or filled in. */
export function AiTag({ className }: { className?: string }) {
  return (
    <span
      className={cn(
        "inline-flex items-center rounded-[6px] bg-accent px-1.5 py-0.5 text-[11px] leading-4 font-semibold tracking-[.02em] text-accent-foreground",
        className,
      )}
    >
      nhờ AI
    </span>
  );
}
