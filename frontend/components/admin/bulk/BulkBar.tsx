"use client";

import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import type { Selection } from "./useSelection";

/** Header checkbox: ticks every row shown, or clears them. */
export function SelectAllBox({ selection, label = "Chọn tất cả" }: { selection: Selection; label?: string }) {
  return (
    <Checkbox
      checked={selection.all ? true : selection.some ? "indeterminate" : false}
      onCheckedChange={(v) => selection.toggleAll(v === true)}
      aria-label={label}
    />
  );
}

/** Row checkbox; clicks do not reach a clickable row underneath. */
export function RowBox({ selection, id, label }: { selection: Selection; id: number; label: string }) {
  return (
    <Checkbox
      checked={selection.has(id)}
      onCheckedChange={(v) => selection.toggle(id, v === true)}
      onClick={(e) => e.stopPropagation()}
      aria-label={label}
    />
  );
}

/** Actions on the ticked rows; floats at the bottom of the screen while the list scrolls. */
export function BulkBar({ selection, noun, children }: { selection: Selection; noun: string; children: React.ReactNode }) {
  const count = selection.selected.length;
  if (count === 0) return null;
  return (
    <div
      role="region"
      aria-label="Thao tác với mục đã chọn"
      className="sticky bottom-4 z-20 flex flex-wrap items-center gap-2 rounded-lg border border-primary/30 bg-card px-3 py-2 shadow-lg"
    >
      <span className="text-sm font-medium tabular-nums" aria-live="polite">
        Đã chọn {count} {noun}
      </span>
      <Button variant="ghost" size="sm" onClick={selection.clear}>
        Bỏ chọn
      </Button>
      <div className="ml-auto flex flex-wrap gap-2">{children}</div>
    </div>
  );
}
