"use client";

import type { LatLngBoundsExpression, LatLngTuple } from "leaflet";
import { memo, useEffect, useMemo, useRef } from "react";
import { Circle, Marker, useMap, useMapEvents } from "react-leaflet";
import { HANOI, type MapBounds } from "@/lib/map/config";
import BaseTiles from "./BaseTiles";
import MapView from "./MapView";
import MarkerClusterGroup from "./MarkerClusterGroup";
import { meIcon, pinIcon } from "./markers";

export type MapPoint = {
  id: number;
  lat: number;
  lng: number;
  /** text on the pin: price ("120k") or a short name */
  label: string;
  closed?: boolean;
  deal?: boolean;
};

/** Part of the map under a panel: pixels from the left, share (0–1) of the height from the bottom. */
export type CoveredArea = { left?: number; bottomShare?: number };

type Props = {
  points: MapPoint[];
  /** User location and search radius (km) */
  center?: { lat: number; lng: number; radiusKm?: number } | null;
  /** venue highlighted from the list (hover) or picked on the map */
  activeId?: number | null;
  /** set when a panel opens with the active venue: the map slides just enough to keep its pin out of this area */
  covered?: CoveredArea;
  onHover?: (id: number | null) => void;
  onSelect?: (id: number) => void;
  /** a click on the map itself: not on a pin, a cluster or a button, and not the end of a drag */
  onBackgroundClick?: () => void;
  /** refits the view to the results whenever they change (off once the user picked an area) */
  fit?: boolean;
  /** the viewport after the user panned or zoomed (not after the map refits itself) */
  onUserMove?: (bounds: MapBounds) => void;
  /** where the zoom buttons go */
  controls?: "top-right" | "bottom-right";
  /** adds "Vị trí của tôi" to the buttons */
  onLocate?: () => void;
  /** results are reloading: old pins fade */
  loading?: boolean;
  className?: string;
  children?: React.ReactNode;
};

/** Search map: price pins clustered when close, the user's position and radius. */
export default function VenueMap({
  points,
  center,
  activeId,
  covered,
  onHover,
  onSelect,
  onBackgroundClick,
  fit = true,
  onUserMove,
  controls,
  onLocate,
  loading,
  className,
  children,
}: Props) {
  const picked = covered && points.find((p) => p.id === activeId);
  return (
    <div className={`relative h-full w-full ${loading ? "mb-map-loading" : ""} ${className ?? ""}`}>
      <MapView center={HANOI} zoom={12} scrollWheelZoom className="h-full w-full" controls={controls} onLocate={onLocate} focus={picked}>
        <BaseTiles />
        {fit && <FitView points={points} center={center} />}
        {onUserMove && <ReportUserMoves onMove={onUserMove} />}
        {onBackgroundClick && <BackgroundClick onClick={onBackgroundClick} />}
        {covered && <RevealActive point={picked} covered={covered} />}
        {center && (
          <>
            {center.radiusKm != null && (
              <Circle
                center={[center.lat, center.lng]}
                radius={center.radiusKm * 1000}
                interactive={false}
                pathOptions={{ color: "#7c3aed", weight: 1, opacity: 0.5, fillOpacity: 0.04 }}
              />
            )}
            <Marker position={[center.lat, center.lng]} icon={meIcon()} interactive={false} keyboard={false} />
          </>
        )}
        <MarkerClusterGroup>
          {points.map((p) => (
            <VenuePin key={p.id} point={p} active={p.id === activeId} onHover={onHover} onSelect={onSelect} />
          ))}
        </MarkerClusterGroup>
      </MapView>
      {children}
    </div>
  );
}

type PinProps = {
  point: MapPoint;
  active: boolean;
  onHover?: (id: number | null) => void;
  onSelect?: (id: number) => void;
};

const VenuePin = memo(function VenuePin({ point, active, onHover, onSelect }: PinProps) {
  const { id, lat, lng, label, closed, deal } = point;
  const icon = useMemo(() => pinIcon(label, { active, closed, deal }), [label, active, closed, deal]);
  // handlers read the latest callbacks without re-binding the marker
  const handlers = useRef({ onHover, onSelect });
  useEffect(() => {
    handlers.current = { onHover, onSelect };
  });
  const events = useMemo(
    () => ({
      click: () => handlers.current.onSelect?.(id),
      mouseover: () => handlers.current.onHover?.(id),
      mouseout: () => handlers.current.onHover?.(null),
    }),
    [id],
  );
  return <Marker position={[lat, lng]} icon={icon} title={label} zIndexOffset={active ? 1000 : 0} eventHandlers={events} />;
});

/** Fits the view to the results whenever the set of points changes. */
function FitView({ points, center }: Pick<Props, "points" | "center">) {
  const map = useMap();
  const key = points.map((p) => p.id).join(",") + (center ? `@${center.lat},${center.lng},${center.radiusKm}` : "");

  useEffect(() => {
    const coords: LatLngTuple[] = points.map((p) => [p.lat, p.lng]);
    if (center) coords.push([center.lat, center.lng]);
    if (coords.length === 0) map.setView(HANOI, 12);
    else if (coords.length === 1) map.setView(coords[0], 15);
    else map.fitBounds(coords as LatLngBoundsExpression, { padding: [48, 48], maxZoom: 16 });
    // rerun only when the set of points actually changes
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, map]);

  return null;
}

/** room around a revealed pin: half its label and the zoom buttons at the sides, its height above */
const PIN_MARGIN = { side: 72, top: 72, bottom: 32 };

/** Slides the map when a venue is picked and its pin would be under the panel; does nothing if the pin is in view. */
function RevealActive({ point, covered }: { point?: MapPoint; covered: CoveredArea }) {
  const map = useMap();
  const { left = 0, bottomShare = 0 } = covered;
  useEffect(() => {
    if (!point) return;
    map.fire("autopanstart"); // not a move by the user, see ReportUserMoves
    map.panInside([point.lat, point.lng], {
      paddingTopLeft: [left + PIN_MARGIN.side, PIN_MARGIN.top],
      paddingBottomRight: [PIN_MARGIN.side, map.getSize().y * bottomShare + PIN_MARGIN.bottom],
    });
    // once per picked venue: the user may then move the map freely
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [map, point?.id, left, bottomShare]);
  return null;
}

function BackgroundClick({ onClick }: { onClick: () => void }) {
  useMapEvents({ click: onClick });
  return null;
}

const round = (n: number) => Math.round(n * 1e5) / 1e5;

/**
 * Reports the viewport after a pan or zoom by the user. Moves the map makes itself (fitting the results, revealing a pin) are
 * ignored: only a move that follows the user's own input (drag, wheel, buttons, keys) counts.
 */
function ReportUserMoves({ onMove }: { onMove: (bounds: MapBounds) => void }) {
  const latest = useRef(onMove);
  useEffect(() => {
    latest.current = onMove;
  });
  const map = useMap();
  useEffect(() => {
    const el = map.getContainer();
    let byUser = false;
    const mark = () => {
      byUser = true;
    };
    const unmark = () => {
      byUser = false;
    };
    const end = () => {
      if (!byUser) return;
      byUser = false;
      const b = map.getBounds();
      latest.current({
        north: round(Math.min(b.getNorth(), 90)),
        south: round(Math.max(b.getSouth(), -90)),
        east: round(Math.min(b.getEast(), 180)),
        west: round(Math.max(b.getWest(), -180)),
      });
    };
    el.addEventListener("pointerdown", mark);
    el.addEventListener("wheel", mark, { passive: true });
    el.addEventListener("keydown", mark);
    map.on("autopanstart", unmark);
    map.on("moveend", end);
    return () => {
      el.removeEventListener("pointerdown", mark);
      el.removeEventListener("wheel", mark);
      el.removeEventListener("keydown", mark);
      map.off("autopanstart", unmark);
      map.off("moveend", end);
    };
  }, [map]);
  return null;
}
