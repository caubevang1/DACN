import { cn } from "@/lib/utils";

type Props = {
  title: React.ReactNode;
  description?: React.ReactNode;
  /** small line above the title (breadcrumb, section name) */
  eyebrow?: React.ReactNode;
  actions?: React.ReactNode;
  className?: string;
};

export function PageHeader({ title, description, eyebrow, actions, className }: Props) {
  return (
    <div className={cn("flex flex-wrap items-end justify-between gap-4", className)}>
      <div className="flex min-w-0 flex-col gap-1">
        {eyebrow && <div className="text-[13px] font-medium text-text-secondary">{eyebrow}</div>}
        <h1 className="text-[26px] leading-8 font-semibold tracking-[-0.01em] md:text-[32px] md:leading-[38px]">{title}</h1>
        {description && <div className="text-[15px] text-text-secondary">{description}</div>}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  );
}
