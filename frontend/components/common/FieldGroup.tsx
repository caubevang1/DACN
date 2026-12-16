import { CircleAlert } from "lucide-react";
import { cn } from "@/lib/utils";

/**
 * A text control drawn inside a {@link FieldBox} or {@link FieldCell}: no frame of its own. The browser's autofill tint
 * is clipped to the text, which is painted over it, so a filled field looks like a typed one.
 */
export const BARE_INPUT = cn(
  "w-full min-w-0 bg-transparent p-0 text-[15px] leading-[22px] outline-none placeholder:text-muted-foreground disabled:cursor-not-allowed",
  "autofill:bg-clip-text autofill:[-webkit-text-fill-color:var(--foreground)]",
);

/** Frame states shared by the single field and the grouped fields: hover, focus (2px dark), error (red), disabled. */
const FRAME = cn(
  "rounded-field border border-border-input bg-card transition-[border-color,box-shadow]",
  "hover:border-foreground focus-within:border-foreground focus-within:ring-1 focus-within:ring-foreground",
  "has-[[aria-invalid=true]]:border-destructive has-[[aria-invalid=true]]:bg-destructive-soft has-[[aria-invalid=true]]:ring-destructive",
  "has-[:disabled]:border-border-soft has-[:disabled]:bg-muted has-[:disabled]:hover:border-border-soft",
);

type FieldBoxProps = {
  label: React.ReactNode;
  /** id of the control inside */
  htmlFor: string;
  error?: string | null;
  hint?: React.ReactNode;
  /** trailing element in the box, e.g. a show-password toggle */
  addon?: React.ReactNode;
  className?: string;
  children: React.ReactNode;
};

/** One field with its label inside the frame (style A), then its error or hint line. */
export function FieldBox({ label, htmlFor, error, hint, addon, className, children }: FieldBoxProps) {
  return (
    <div className={cn("flex min-w-0 flex-col gap-1.5", className)}>
      <div className={cn(FRAME, "group/field flex items-center gap-2 pr-1.5")}>
        <label htmlFor={htmlFor} className="flex min-w-0 flex-1 cursor-text flex-col gap-0.5 py-2.5 pl-3.5">
          <span
            className={cn(
              "text-[11px] leading-4 font-medium text-muted-foreground",
              error && "text-destructive-foreground",
              "group-has-[:disabled]/field:text-zinc-400",
            )}
          >
            {label}
          </span>
          {children}
        </label>
        {addon}
      </div>
      <FieldMessage id={htmlFor} error={error} hint={hint} />
    </div>
  );
}

/** Error (red, with an icon) or hint line under a field; ids match {@link fieldAria}. */
export function FieldMessage({ id, error, hint }: { id: string; error?: string | null; hint?: React.ReactNode }) {
  if (error) {
    return (
      <p id={`${id}-error`} className="flex items-center gap-1.5 text-[13px] text-destructive-foreground">
        <CircleAlert className="size-4 shrink-0" aria-hidden />
        {error}
      </p>
    );
  }
  return hint ? (
    <p id={`${id}-hint`} className="text-[13px] text-text-secondary">
      {hint}
    </p>
  ) : null;
}

/** Several fields in one frame, split into rows ({@link FieldRow}) and cells ({@link FieldCell}). */
export function FieldGroup({ className, ...props }: React.ComponentProps<"div">) {
  return <div className={cn(FRAME, "overflow-hidden", className)} {...props} />;
}

/** One row of a {@link FieldGroup}; `columns` is a CSS grid template, e.g. "1fr 1fr". */
export function FieldRow({ columns = "1fr", className, style, ...props }: React.ComponentProps<"div"> & { columns?: string }) {
  return (
    <div
      className={cn("grid border-t border-border-input first:border-t-0", className)}
      style={{ gridTemplateColumns: columns, ...style }}
      {...props}
    />
  );
}

const CELL = "flex min-w-0 flex-col gap-0.5 border-l border-border-input bg-transparent px-3.5 py-2.5 text-left first:border-l-0";

/** Label over a value inside a cell. */
function CellBody({ label, children }: { label: React.ReactNode; children: React.ReactNode }) {
  return (
    <>
      <span className="text-[11px] leading-4 font-bold tracking-[.02em] text-foreground uppercase">{label}</span>
      {typeof children === "string" ? <span className="truncate text-sm text-zinc-700">{children}</span> : children}
    </>
  );
}

/** A cell of a {@link FieldRow} wrapping a control (an input, a select). */
export function FieldCell({ label, className, children, ...props }: React.ComponentProps<"label"> & { label: React.ReactNode }) {
  return (
    <label className={cn(CELL, "cursor-text", className)} {...props}>
      <CellBody label={label}>{children}</CellBody>
    </label>
  );
}
