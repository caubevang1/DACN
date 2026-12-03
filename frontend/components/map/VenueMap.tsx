"use client";

import "leaflet/dist/leaflet.css";
import type { LatLngBoundsExpression, LatLngExpression } from "leaflet";
import Link from "next/link";
import { useEffect } from "react";
import { Circle, CircleMarker, MapContainer, Popup, TileLayer, useMap } from "react-leaflet";

/** Hanoi center (Hoan Kiem Lake) when there are no points. */
const HANOI: LatLngExpression = [21.0285, 105.8542];

export type MapPoint = {
  id: number;
  slug: string;
  name: string;
  lat: number;
  lng: number;
  subtitle?: string | null;
};

type Props = {
  points: MapPoint[];
  /** User location and search radius (km) */
  center?: { lat: number; lng: number; radiusKm?: number } | null;
  selectedId?: number | null;
  onSelect?: (id: number) => void;
  className?: string;
  zoom?: number;
};

/** OpenStreetMap map; venues drawn as circles (no marker images needed). */
export default function VenueMap({ points, center, selectedId, onSelect, className, zoom = 13 }: Props) {
  return (
    <MapContainer center={HANOI} zoom={zoom} scrollWheelZoom className={className ?? "h-full w-full"}>
      <TileLayer
        attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
        url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
      />
      <FitView points={points} center={center} zoom={zoom} />
      {center && (
        <>
          {center.radiusKm != null && (
            <Circle
              center={[center.lat, center.lng]}
              radius={center.radiusKm * 1000}
              pathOptions={{ color: "#2563eb", weight: 1, fillOpacity: 0.05 }}
            />
          )}
          <CircleMarker
            center={[center.lat, center.lng]}
            radius={6}
            pathOptions={{ color: "#fff", weight: 2, fillColor: "#2563eb", fillOpacity: 1 }}
          />
        </>
      )}
      {points.map((p) => {
        const selected = p.id === selectedId;
        return (
          <CircleMarker
            key={p.id}
            center={[p.lat, p.lng]}
            radius={selected ? 10 : 7}
            pathOptions={{
              color: "#fff",
              weight: 2,
              fillColor: selected ? "#dc2626" : "#18181b",
              fillOpacity: 0.9,
            }}
            eventHandlers={{ click: () => onSelect?.(p.id) }}
          >
            <Popup>
              <Link href={`/venues/${p.slug}`} className="font-semibold">
                {p.name}
              </Link>
              {p.subtitle && <div>{p.subtitle}</div>}
            </Popup>
          </CircleMarker>
        );
      })}
    </MapContainer>
  );
}

/** Fits the view to the points whenever the results change. */
function FitView({ points, center, zoom }: Pick<Props, "points" | "center"> & { zoom: number }) {
  const map = useMap();
  const key = points.map((p) => p.id).join(",") + (center ? `@${center.lat},${center.lng},${center.radiusKm}` : "");

  useEffect(() => {
    const coords: [number, number][] = points.map((p) => [p.lat, p.lng]);
    if (center) coords.push([center.lat, center.lng]);
    if (coords.length === 0) {
      map.setView(HANOI, 12);
    } else if (coords.length === 1) {
      map.setView(coords[0], Math.max(zoom, 15));
    } else {
      map.fitBounds(coords as LatLngBoundsExpression, { padding: [32, 32], maxZoom: 16 });
    }
    // rerun only when the set of points actually changes
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, map]);

  return null;
}
