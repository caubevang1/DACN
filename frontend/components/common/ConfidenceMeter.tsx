import { confidenceTone } from "@/lib/ui/status";
import { cn } from "@/lib/utils";

const BAR = { success: "bg-success-dot", warning: "bg-warning-dot", danger: "bg-destructive", neutral: "bg-zinc-400" };

/** AI confidence: bar plus the percentage, so it never relies on colour. */
export function ConfidenceMeter({ value, className }: { value: number | null; className?: string }) {
  const pct = value == null ? null : Math.round(value * 100);
  return (
    <span className={cn("inline-flex items-center gap-2", className)}>
      <span className="h-1.5 w-14 shrink-0 overflow-hidden rounded-full bg-border" aria-hidden>
        <span className={cn("block h-full rounded-full", BAR[confidenceTone(value)])} style={{ width: `${pct ?? 0}%` }} />
      </span>
      <span className="text-xs font-medium tabular-nums">{pct == null ? "—" : `${pct}%`}</span>
    </span>
  );
}

const RING = { success: "#059669", warning: "#d97706", danger: "#dc2626", neutral: "#a1a1aa" };
const TEXT = { success: "text-emerald-700", warning: "text-amber-800", danger: "text-red-700", neutral: "text-text-secondary" };

/** AI confidence as a ring with the percentage inside (≥ 85% green, 60–84% amber, below red). */
export function ConfidenceRing({ value, className }: { value: number | null; className?: string }) {
  const pct = value == null ? null : Math.round(value * 100);
  const tone = confidenceTone(value);
  return (
    <span
      role="img"
      aria-label={pct == null ? "Chưa có độ tin cậy" : `Độ tin cậy ${pct}%`}
      className={cn("relative flex size-14 shrink-0 items-center justify-center rounded-full", className)}
      style={{ background: `conic-gradient(${RING[tone]} ${pct ?? 0}%, #e4e4e7 0)` }}
    >
      <span className="absolute inset-[5px] rounded-full bg-card" />
      <b className={cn("relative text-sm font-semibold tabular-nums", TEXT[tone])}>{pct == null ? "—" : `${pct}%`}</b>
    </span>
  );
}
