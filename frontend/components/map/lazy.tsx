"use client";

import dynamic from "next/dynamic";
import MapPlaceholder from "./MapPlaceholder";

/** Leaflet needs window: maps load in the browser only, all with the same placeholder. */
export const LazyVenueMap = dynamic(() => import("./VenueMap"), { ssr: false, loading: MapPlaceholder });
export const LazyPinMap = dynamic(() => import("./PinMap"), { ssr: false, loading: MapPlaceholder });
export const LazyCompareMap = dynamic(() => import("./CompareMap"), {
  ssr: false,
  loading: MapPlaceholder,
});
export const LazyLocationMap = dynamic(() => import("./LocationMap"), { ssr: false, loading: MapPlaceholder });
