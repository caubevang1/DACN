"use client";

import "leaflet/dist/leaflet.css";
import { CircleMarker, MapContainer, Polyline, TileLayer, Tooltip } from "react-leaflet";

type Point = { lat: number; lng: number; label: string };

/** Two points: current location (gray) and proposed location (red). */
export default function CompareMap({ before, after }: { before: Point | null; after: Point }) {
  const points: [number, number][] = before ? [[before.lat, before.lng], [after.lat, after.lng]] : [[after.lat, after.lng]];
  return (
    <MapContainer
      bounds={points.length > 1 ? points : undefined}
      center={points.length === 1 ? points[0] : undefined}
      zoom={points.length === 1 ? 16 : undefined}
      boundsOptions={{ padding: [40, 40], maxZoom: 17 }}
      scrollWheelZoom
      className="h-full w-full"
    >
      <TileLayer
        attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
        url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
      />
      {before && <Polyline positions={points} pathOptions={{ color: "#71717a", dashArray: "4 6", weight: 2 }} />}
      {before && (
        <CircleMarker center={[before.lat, before.lng]} radius={8} pathOptions={{ color: "#fff", weight: 2, fillColor: "#71717a", fillOpacity: 1 }}>
          <Tooltip>{before.label}</Tooltip>
        </CircleMarker>
      )}
      <CircleMarker center={[after.lat, after.lng]} radius={9} pathOptions={{ color: "#fff", weight: 2, fillColor: "#dc2626", fillOpacity: 1 }}>
        <Tooltip permanent direction="top">
          {after.label}
        </Tooltip>
      </CircleMarker>
    </MapContainer>
  );
}
