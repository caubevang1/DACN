"use client";

import { ToggleGroup, ToggleGroupItem } from "@/components/ui/toggle-group";
import { cn } from "@/lib/utils";

export type PillOption<T extends string> = { value: T; label: React.ReactNode; disabled?: boolean };

type Props<T extends string> = {
  value: T;
  onChange: (value: T) => void;
  options: PillOption<T>[];
  /** names the group for screen readers */
  label: string;
  className?: string;
  /** smaller pills (map overlays, mobile) */
  size?: "sm";
};

/** Style A single choice as round pills; the chosen one has a 2px dark border. Picking it again keeps it. */
export function PillGroup<T extends string>({ value, onChange, options, label, className, size }: Props<T>) {
  return (
    <ToggleGroup
      type="single"
      variant="pill"
      size="pill"
      spacing={2}
      value={value}
      onValueChange={(v) => v && onChange(v as T)}
      aria-label={label}
      className={cn("flex-wrap", className)}
    >
      {options.map((o) => (
        <ToggleGroupItem
          key={o.value}
          value={o.value}
          disabled={o.disabled}
          className={cn(
            "px-4 text-sm font-normal data-[state=on]:px-[15px]",
            size === "sm" && "h-[34px] px-3.5 text-[13px] data-[state=on]:px-[13px]",
          )}
        >
          {o.label}
        </ToggleGroupItem>
      ))}
    </ToggleGroup>
  );
}
