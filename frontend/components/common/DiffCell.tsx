import { ArrowRight } from "lucide-react";

/** Old value struck through, then the new one ("120.000đ → 130.000đ"). */
export function DiffCell({ before, after }: { before: React.ReactNode | null; after: React.ReactNode | null }) {
  return (
    <span className="inline-flex flex-wrap items-center gap-1.5">
      {before != null && <del className="rounded-sm bg-destructive-soft px-1 py-px text-red-800 decoration-red-800/50">{before}</del>}
      {before != null && after != null && <ArrowRight className="size-3 text-muted-foreground" aria-hidden />}
      {after != null && <ins className="rounded-sm bg-success-soft px-1 py-px font-medium text-emerald-800 no-underline">{after}</ins>}
    </span>
  );
}
