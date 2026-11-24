"use client";

import dynamic from "next/dynamic";

/** Leaflet cần window: chỉ nạp ở trình duyệt. */
const LazyVenueMap = dynamic(() => import("./VenueMap"), {
  ssr: false,
  loading: () => <div className="h-full w-full animate-pulse bg-zinc-100 dark:bg-zinc-900" aria-label="Đang tải bản đồ" />,
});

export default LazyVenueMap;
export type { MapPoint } from "./VenueMap";
