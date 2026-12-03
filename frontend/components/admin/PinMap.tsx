"use client";

import "leaflet/dist/leaflet.css";
import { useEffect } from "react";
import { CircleMarker, MapContainer, TileLayer, useMap, useMapEvents } from "react-leaflet";

const HANOI: [number, number] = [21.0285, 105.8542];

type Props = {
  lat: number | null;
  lng: number | null;
  onPick: (lat: number, lng: number) => void;
};

/** Click the map to pin the venue's coordinates. */
export default function PinMap({ lat, lng, onPick }: Props) {
  const point: [number, number] | null = lat != null && lng != null ? [lat, lng] : null;
  return (
    <MapContainer center={point ?? HANOI} zoom={point ? 16 : 12} scrollWheelZoom className="h-full w-full cursor-crosshair">
      <TileLayer
        attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
        url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
      />
      <ClickToPick onPick={onPick} />
      <FollowPoint point={point} />
      {point && (
        <CircleMarker center={point} radius={9} pathOptions={{ color: "#fff", weight: 2, fillColor: "#dc2626", fillOpacity: 1 }} />
      )}
    </MapContainer>
  );
}

function ClickToPick({ onPick }: { onPick: Props["onPick"] }) {
  useMapEvents({
    click(e) {
      onPick(Number(e.latlng.lat.toFixed(6)), Number(e.latlng.lng.toFixed(6)));
    },
  });
  return null;
}

/** Pans to manually entered coordinates (keeps the zoom when close enough). */
function FollowPoint({ point }: { point: [number, number] | null }) {
  const map = useMap();
  const lat = point?.[0];
  const lng = point?.[1];
  useEffect(() => {
    if (lat == null || lng == null) return;
    if (!map.getBounds().contains([lat, lng])) map.setView([lat, lng], Math.max(map.getZoom(), 15));
  }, [lat, lng, map]);
  return null;
}
