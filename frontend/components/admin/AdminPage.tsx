import { ChevronLeft } from "lucide-react";
import Link from "next/link";
import { cn } from "@/lib/utils";

/** Admin page body (the navigation is in the site header): style A width and padding, then the title row. */
export function AdminPage({
  title,
  description,
  back,
  actions,
  className,
  children,
}: {
  title: React.ReactNode;
  description?: React.ReactNode;
  /** small link above the title */
  back?: { href: string; label: string };
  actions?: React.ReactNode;
  className?: string;
  children: React.ReactNode;
}) {
  return (
    <main className={cn("mx-auto flex w-full max-w-[1440px] min-w-0 flex-1 flex-col gap-6 px-5 pt-6 pb-12 md:px-12 md:pt-9", className)}>
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div className="flex min-w-0 flex-col gap-1.5">
          {back && (
            <Link href={back.href} className="flex w-fit items-center gap-1 text-[13px] text-text-secondary hover:text-foreground">
              <ChevronLeft className="size-4" aria-hidden />
              {back.label}
            </Link>
          )}
          <h1 className="flex flex-wrap items-center gap-3 text-[26px] leading-8 font-semibold tracking-[-0.01em] md:text-[28px] md:leading-[34px]">
            {title}
          </h1>
          {description && <p className="text-[15px] text-text-secondary">{description}</p>}
        </div>
        {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
      </div>
      {children}
    </main>
  );
}
