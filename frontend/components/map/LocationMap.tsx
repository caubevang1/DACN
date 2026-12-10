"use client";

import { useMemo } from "react";
import { Marker } from "react-leaflet";
import BaseTiles from "./BaseTiles";
import MapView from "./MapView";
import { dotIcon } from "./markers";

/** Small map with one venue (detail page). */
export default function LocationMap({ lat, lng, name, muted }: { lat: number; lng: number; name: string; muted?: boolean }) {
  const icon = useMemo(() => dotIcon(muted), [muted]);
  return (
    <MapView center={[lat, lng]} zoom={16} scrollWheelZoom={false} className="h-full w-full">
      <BaseTiles />
      <Marker position={[lat, lng]} icon={icon} title={name} keyboard={false} />
    </MapView>
  );
}
