"use client";

import dynamic from "next/dynamic";

/** Leaflet needs window: load in the browser only. */
const LazyVenueMap = dynamic(() => import("./VenueMap"), {
  ssr: false,
  loading: () => <div className="h-full w-full animate-pulse bg-zinc-100 dark:bg-zinc-900" aria-label="Đang tải bản đồ" />,
});

export default LazyVenueMap;
export type { MapPoint } from "./VenueMap";
