import { Bot } from "lucide-react";
import { cn } from "@/lib/utils";

/** Small robot mark ("nhờ AI") next to what the assistant understood or filled in. */
export function AiTag({ className }: { className?: string }) {
  return (
    <span
      role="img"
      aria-label="nhờ AI"
      title="nhờ AI"
      className={cn("inline-flex items-center rounded-[6px] bg-accent px-1 py-0.5 text-accent-foreground", className)}
    >
      <Bot className="size-3.5" aria-hidden />
    </span>
  );
}
