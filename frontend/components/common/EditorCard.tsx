import { Notice } from "@/components/common/Notice";
import type { SaveError } from "@/lib/api/saveError";
import { cn } from "@/lib/utils";

type Props = {
  id?: string;
  title: React.ReactNode;
  /** small text under the title */
  description?: React.ReactNode;
  /** right side of the header: badges, secondary actions */
  actions?: React.ReactNode;
  /** last failed save of this card */
  error?: SaveError | null;
  /** bottom bar: unsaved-state text on the left, buttons on the right */
  footer?: React.ReactNode;
  className?: string;
  bodyClassName?: string;
  children: React.ReactNode;
};

/** Card holding one independently saved part of a form (header, body, save bar). */
export function EditorCard({ id, title, description, actions, error, footer, className, bodyClassName, children }: Props) {
  const headingId = id ? `${id}-heading` : undefined;
  return (
    <section id={id} aria-labelledby={headingId} className={cn("scroll-mt-24 rounded-lg border bg-card", className)}>
      <div className="flex flex-wrap items-center justify-between gap-3 border-b px-5 py-4">
        <div className="flex min-w-0 flex-col gap-0.5">
          <h2 id={headingId} className="flex flex-wrap items-center gap-2.5 text-base font-semibold">
            {title}
          </h2>
          {description && <p className="text-xs text-muted-foreground">{description}</p>}
        </div>
        {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
      </div>
      {error && (
        <Notice tone="danger" title={error.text} className="mx-5 mt-4">
          {error.problems.length > 0 && (
            <ul className="list-disc pl-4">
              {error.problems.map((p) => (
                <li key={p}>{p}</li>
              ))}
            </ul>
          )}
        </Notice>
      )}
      <div className={cn("p-5", bodyClassName)}>{children}</div>
      {footer && <div className="flex flex-wrap items-center justify-end gap-2 rounded-b-lg border-t bg-background px-5 py-3">{footer}</div>}
    </section>
  );
}
