"use client";

import { useState } from "react";
import { Slider } from "@/components/ui/slider";
import { DEFAULT_RADIUS_KM, without } from "@/lib/search/params";
import { cn } from "@/lib/utils";

type Props = { params: URLSearchParams; onApply: (next: URLSearchParams) => void; className?: string };

/** Search radius of the "Gần tôi" tab, 1–20 km; searches when the thumb is released. */
export function RadiusSlider({ params, onApply, className }: Props) {
  const applied = Number(params.get("radiusKm") ?? DEFAULT_RADIUS_KM);
  // the value being dragged, until the URL moves on from the one it started at
  const [drag, setDrag] = useState<{ from: number; km: number } | null>(null);
  const km = drag?.from === applied ? drag.km : applied;

  function commit(value: number) {
    const next = without(params, ["radiusKm"]);
    next.set("radiusKm", String(value));
    onApply(next);
  }

  return (
    <div className={cn("flex items-center gap-3 text-sm", className)}>
      <span className="shrink-0">
        Trong <b className="font-semibold tabular-nums">{km} km</b>
      </span>
      <Slider
        min={1}
        max={20}
        step={1}
        value={[km]}
        onValueChange={([v]) => setDrag({ from: applied, km: v })}
        onValueCommit={([v]) => commit(v)}
        aria-label="Bán kính tìm (km)"
        className="w-36"
      />
    </div>
  );
}
