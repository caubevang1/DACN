"use client";

import type { LatLngTuple } from "leaflet";
import { useEffect, useMemo } from "react";
import { Marker, useMap, useMapEvents } from "react-leaflet";
import { HANOI } from "@/lib/map/config";
import BaseTiles from "./BaseTiles";
import MapView from "./MapView";
import { dotIcon } from "./markers";

type Props = {
  lat: number | null;
  lng: number | null;
  onPick: (lat: number, lng: number) => void;
};

const fix = (n: number) => Number(n.toFixed(6));

/** Click the map, or drag the pin, to set the venue's coordinates. */
export default function PinMap({ lat, lng, onPick }: Props) {
  const point: LatLngTuple | null = lat != null && lng != null ? [lat, lng] : null;
  const icon = useMemo(() => dotIcon(), []);
  const events = useMemo(
    () => ({
      dragend: (e: { target: { getLatLng: () => { lat: number; lng: number } } }) => {
        const p = e.target.getLatLng();
        onPick(fix(p.lat), fix(p.lng));
      },
    }),
    [onPick],
  );
  return (
    <MapView center={point ?? HANOI} zoom={point ? 16 : 12} scrollWheelZoom className="h-full w-full cursor-crosshair">
      <BaseTiles />
      <ClickToPick onPick={onPick} />
      <FollowPoint point={point} />
      {point && <Marker position={point} icon={icon} draggable eventHandlers={events} title="Kéo để chỉnh vị trí" />}
    </MapView>
  );
}

function ClickToPick({ onPick }: { onPick: Props["onPick"] }) {
  useMapEvents({
    click(e) {
      onPick(fix(e.latlng.lat), fix(e.latlng.lng));
    },
  });
  return null;
}

/** Pans to manually entered coordinates (keeps the zoom when close enough). */
function FollowPoint({ point }: { point: LatLngTuple | null }) {
  const map = useMap();
  const lat = point?.[0];
  const lng = point?.[1];
  useEffect(() => {
    if (lat == null || lng == null) return;
    if (!map.getBounds().contains([lat, lng])) map.setView([lat, lng], Math.max(map.getZoom(), 15));
  }, [lat, lng, map]);
  return null;
}
