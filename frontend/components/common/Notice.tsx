import { CircleAlert, CircleCheck, Info, Sparkles, TriangleAlert } from "lucide-react";
import { cn } from "@/lib/utils";

export type NoticeTone = "danger" | "warning" | "info" | "success" | "primary";

const TONE: Record<NoticeTone, { box: string; icon: React.ComponentType<{ className?: string }>; iconColor: string }> = {
  danger: { box: "border-destructive-border bg-destructive-soft text-red-900", icon: CircleAlert, iconColor: "text-destructive" },
  warning: { box: "border-warning-border bg-warning-soft text-amber-900", icon: TriangleAlert, iconColor: "text-warning-dot" },
  info: { box: "border-info-border bg-info-soft text-blue-900", icon: Info, iconColor: "text-info-dot" },
  success: { box: "border-success-border bg-success-soft text-emerald-900", icon: CircleCheck, iconColor: "text-success-dot" },
  primary: { box: "border-accent-border bg-accent text-violet-950", icon: Sparkles, iconColor: "text-primary" },
};

type Props = {
  tone: NoticeTone;
  title?: React.ReactNode;
  /** right-side actions (buttons, links) */
  action?: React.ReactNode;
  className?: string;
  children?: React.ReactNode;
};

/** Inline message box. Errors are announced (role=alert), the rest politely (role=status). */
export function Notice({ tone, title, action, className, children }: Props) {
  const t = TONE[tone];
  const Icon = t.icon;
  return (
    <div
      role={tone === "danger" ? "alert" : "status"}
      className={cn("flex items-start gap-3 rounded-[10px] border px-4 py-3 text-[13px] leading-[18px]", t.box, className)}
    >
      <Icon className={cn("mt-px size-4 shrink-0", t.iconColor)} aria-hidden />
      <div className="min-w-0 flex-1">
        {title && <p className="font-semibold">{title}</p>}
        {children && <div className={cn(title && "mt-0.5")}>{children}</div>}
      </div>
      {action && <div className="flex shrink-0 items-center gap-2">{action}</div>}
    </div>
  );
}
