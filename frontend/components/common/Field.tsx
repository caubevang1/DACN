import { Label } from "@/components/ui/label";
import { cn } from "@/lib/utils";
import { BARE_INPUT, FieldBox, FieldMessage } from "./FieldGroup";

type FieldProps = {
  label: React.ReactNode;
  /** id of the control inside, for the label and the hint/error links */
  htmlFor: string;
  error?: string | null;
  hint?: React.ReactNode;
  className?: string;
  children: React.ReactNode;
};

/** Label above any control (select, picker, group), then its error or hint line. */
export function Field({ label, htmlFor, error, hint, className, children }: FieldProps) {
  return (
    <div className={cn("flex min-w-0 flex-col gap-1.5", className)}>
      <Label htmlFor={htmlFor} className="text-sm leading-5 font-semibold">
        {label}
      </Label>
      {children}
      <FieldMessage id={htmlFor} error={error} hint={hint} />
    </div>
  );
}

/** aria props tying a control to the error or hint line rendered by {@link Field}. */
export function fieldAria(id: string, error?: string | null, hint?: unknown) {
  return {
    id,
    "aria-invalid": error ? true : undefined,
    "aria-describedby": error ? `${id}-error` : hint ? `${id}-hint` : undefined,
  } as const;
}

type FormFieldProps = React.ComponentProps<"input"> & {
  label: React.ReactNode;
  name: string;
  error?: string | null;
  hint?: React.ReactNode;
  /** trailing element inside the row, e.g. a show-password toggle */
  addon?: React.ReactNode;
};

/** Text input with its label inside the frame (style A) and its own error line. */
export function FormField({ label, name, error, hint, addon, className, ...input }: FormFieldProps) {
  const id = input.id ?? name;
  return (
    <FieldBox label={label} htmlFor={id} error={error} hint={hint} addon={addon} className={className}>
      <input name={name} className={BARE_INPUT} {...input} {...fieldAria(id, error, hint)} />
    </FieldBox>
  );
}
