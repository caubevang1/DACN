"use client";

import { Heart } from "lucide-react";
import { useSavedVenue } from "@/lib/saved/SavedVenues";
import { cn } from "@/lib/utils";

type Props = { venueId: number; name: string; className?: string };

/** Round heart over a venue picture (tile, map panel). */
export function SaveHeart({ venueId, name, className }: Props) {
  const { saved, toggle } = useSavedVenue(venueId, name);
  return (
    <button
      type="button"
      onClick={toggle}
      aria-pressed={saved}
      aria-label={saved ? `Bỏ lưu ${name}` : `Lưu ${name}`}
      className={cn(
        "flex size-8 cursor-pointer items-center justify-center rounded-full bg-white/90 text-zinc-700 shadow-sm transition-transform hover:scale-105 focus-visible:ring-2 focus-visible:ring-foreground focus-visible:outline-none",
        className,
      )}
    >
      <Heart className={cn("size-[18px]", saved && "fill-primary text-primary")} aria-hidden />
    </button>
  );
}
