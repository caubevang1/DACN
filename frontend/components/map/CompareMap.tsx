"use client";

import type { LatLngTuple } from "leaflet";
import { useMemo } from "react";
import { Marker, Polyline, Tooltip } from "react-leaflet";
import BaseTiles from "./BaseTiles";
import MapView from "./MapView";
import { dotIcon } from "./markers";

type Point = { lat: number; lng: number; label: string };

/** Two points: current location (gray) and proposed location (violet). */
export default function CompareMap({ before, after }: { before: Point | null; after: Point }) {
  const points: LatLngTuple[] = before
    ? [
        [before.lat, before.lng],
        [after.lat, after.lng],
      ]
    : [[after.lat, after.lng]];
  const [oldIcon, newIcon] = useMemo(() => [dotIcon(true), dotIcon()], []);
  return (
    <MapView
      bounds={points.length > 1 ? points : undefined}
      center={points.length === 1 ? points[0] : undefined}
      zoom={points.length === 1 ? 16 : undefined}
      boundsOptions={{ padding: [40, 40], maxZoom: 17 }}
      scrollWheelZoom
      className="h-full w-full"
    >
      <BaseTiles />
      {before && <Polyline positions={points} pathOptions={{ color: "#71717a", dashArray: "4 6", weight: 2 }} />}
      {before && (
        <Marker position={[before.lat, before.lng]} icon={oldIcon}>
          <Tooltip direction="top" offset={[0, -10]}>
            {before.label}
          </Tooltip>
        </Marker>
      )}
      <Marker position={[after.lat, after.lng]} icon={newIcon}>
        <Tooltip permanent direction="top" offset={[0, -10]}>
          {after.label}
        </Tooltip>
      </Marker>
    </MapView>
  );
}
