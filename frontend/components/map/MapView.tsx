"use client";

import "leaflet/dist/leaflet.css";
import "@/app/leaflet-theme.css";
import { LeafletContext, createLeafletContext, type LeafletContextInterface } from "@react-leaflet/core";
import { Map as LeafletMap, type FitBoundsOptions, type LatLngBoundsExpression, type LatLngExpression, type MapOptions } from "leaflet";
import { useCallback, useEffect, useRef, useState, type ReactNode } from "react";
import { MAX_ZOOM } from "@/lib/map/config";
import MapControls, { type ControlsPlace } from "./MapControls";

type Props = MapOptions & {
  center?: LatLngExpression;
  zoom?: number;
  bounds?: LatLngBoundsExpression;
  boundsOptions?: FitBoundsOptions;
  className?: string;
  /** where the zoom buttons go (style A stack), or false for none */
  controls?: ControlsPlace | false;
  /** adds "Vị trí của tôi" to the buttons */
  onLocate?: () => void;
  /** point the zoom buttons zoom around */
  focus?: { lat: number; lng: number };
  children?: ReactNode;
};

/**
 * Drop-in for react-leaflet's MapContainer that survives pages kept hidden in <Activity>
 * (Next.js cacheComponents keeps the previous page for back navigation). While hidden, effects are
 * cleaned up but the DOM stays: MapContainer removes the map then, and on the way back its layers
 * hit the removed map. Here the map is removed only once its container has really left the document;
 * when the page is shown again the map is just resized.
 */
export default function MapView({ center, zoom, bounds, boundsOptions, className, controls = "top-right", onLocate, focus, children, ...options }: Props) {
  const [context, setContext] = useState<LeafletContextInterface | null>(null);
  const mapRef = useRef<LeafletMap | null>(null);
  const nodeRef = useRef<HTMLDivElement | null>(null);

  // created once, like MapContainer: later prop changes are applied by child components (useMap)
  const attach = useCallback((node: HTMLDivElement | null) => {
    if (node === null) return;
    nodeRef.current = node;
    if (mapRef.current) return;
    // Leaflet's own zoom control is replaced by MapControls
    const map = new LeafletMap(node, { maxZoom: MAX_ZOOM, ...options, zoomControl: false });
    if (center != null && zoom != null) map.setView(center, zoom);
    else if (bounds != null) map.fitBounds(bounds, boundsOptions);
    mapRef.current = map;
    setContext(createLeafletContext(map));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    const map = mapRef.current;
    const node = nodeRef.current;
    // shown again after being hidden (display: none): tiles need the real size
    map?.invalidateSize();
    return () => {
      // hidden: the container is still in the document, keep the map; unmounted: free it
      setTimeout(() => {
        if (map && node && !node.isConnected && mapRef.current === map) {
          map.remove();
          mapRef.current = null;
        }
      }, 0);
    };
  }, [context]);

  return (
    <div ref={attach} className={className}>
      {context && (
        <LeafletContext value={context}>
          {children}
          {controls && <MapControls place={controls} onLocate={onLocate} focus={focus} />}
        </LeafletContext>
      )}
    </div>
  );
}
