import { cn } from "@/lib/utils";

type Props = {
  icon: React.ComponentType<{ className?: string }>;
  title: React.ReactNode;
  description?: React.ReactNode;
  /** links or buttons; style A uses link-style actions here */
  action?: React.ReactNode;
  /** dashed frame around the state (an empty list on its own) */
  framed?: boolean;
  className?: string;
};

/** Nothing to show: a bare icon, a title, one line of help and what to do next. */
export function EmptyState({ icon: Icon, title, description, action, framed, className }: Props) {
  return (
    <div className={cn("flex flex-col items-start gap-2 px-7 py-7", framed && "rounded-card border border-dashed border-border-soft", className)}>
      <Icon className="mb-1 size-6 text-foreground" aria-hidden />
      <p className="text-lg leading-6 font-semibold">{title}</p>
      {description && <p className="max-w-md text-[15px] text-text-secondary">{description}</p>}
      {action && <div className="mt-2 flex flex-wrap items-center gap-4">{action}</div>}
    </div>
  );
}
