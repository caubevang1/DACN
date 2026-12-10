import type { LatLngTuple } from "leaflet";

/**
 * OpenFreeMap "Liberty" vector style: no API key, no usage limit
 * (CARTO basemaps need a key, Stadia needs one on a real domain).
 */
export const MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty";
export const MAP_ATTRIBUTION =
  '<a href="https://openfreemap.org">OpenFreeMap</a> &copy; <a href="https://www.openmaptiles.org/">OpenMapTiles</a> ' +
  '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>';

/** Closest zoom of every map (street level); marker clusters need the map to have one. */
export const MAX_ZOOM = 19;

/** Hanoi centre (Hoan Kiem Lake), used when there is nothing to fit. */
export const HANOI: LatLngTuple = [21.0285, 105.8542];

/** Map viewport as sent to /api/venues ("search as the map moves"). */
export type MapBounds = { north: number; south: number; east: number; west: number };
