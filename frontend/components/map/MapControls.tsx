"use client";

import L from "leaflet";
import { Minus, Navigation, Plus } from "lucide-react";
import { useEffect, useRef } from "react";
import { useMap } from "react-leaflet";
import { cn } from "@/lib/utils";

export type ControlsPlace = "top-right" | "bottom-right";

type Props = {
  place?: ControlsPlace;
  /** adds "Vị trí của tôi" on top of the zoom buttons */
  onLocate?: () => void;
  /** the zoom buttons keep this point in place while it is in view, instead of the middle of the map */
  focus?: { lat: number; lng: number };
  /** extra offset, e.g. above a bottom sheet */
  className?: string;
};

const BUTTON =
  "flex size-[34px] cursor-pointer items-center justify-center bg-card text-zinc-700 hover:bg-muted focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-ring";

/** Style A map buttons: a white stack of 34px buttons (locate, zoom in, zoom out) over the map. */
export default function MapControls({ place = "top-right", onLocate, focus, className }: Props) {
  const map = useMap();
  const ref = useRef<HTMLDivElement>(null);

  // clicks and scrolls on the buttons must not reach the map (no pan, no zoom)
  useEffect(() => {
    if (!ref.current) return;
    L.DomEvent.disableClickPropagation(ref.current);
    L.DomEvent.disableScrollPropagation(ref.current);
  }, []);

  function zoomBy(step: 1 | -1) {
    const zoom = Math.min(map.getMaxZoom(), Math.max(map.getMinZoom(), map.getZoom() + step));
    if (focus && map.getBounds().contains(focus)) map.setZoomAround(focus, zoom);
    else map.setZoom(zoom);
  }

  return (
    <div
      ref={ref}
      data-slot="map-controls"
      className={cn(
        "absolute z-[1000] flex flex-col divide-y divide-border overflow-hidden rounded-md border border-border bg-card shadow-sm",
        place === "top-right" ? "top-3 right-3" : "right-4 bottom-10",
        className,
      )}
    >
      {onLocate && (
        <button type="button" className={BUTTON} aria-label="Vị trí của tôi" onClick={onLocate}>
          <Navigation className="size-4" aria-hidden />
        </button>
      )}
      <button type="button" className={BUTTON} aria-label="Phóng to" onClick={() => zoomBy(1)}>
        <Plus className="size-4" aria-hidden />
      </button>
      <button type="button" className={BUTTON} aria-label="Thu nhỏ" onClick={() => zoomBy(-1)}>
        <Minus className="size-4" aria-hidden />
      </button>
    </div>
  );
}
