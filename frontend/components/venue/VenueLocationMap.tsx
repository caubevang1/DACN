"use client";

import LazyVenueMap from "@/components/map/LazyVenueMap";

/** Bản đồ nhỏ một quán ở trang chi tiết. */
export default function VenueLocationMap(props: { id: number; slug: string; name: string; lat: number; lng: number }) {
  return <LazyVenueMap points={[props]} selectedId={props.id} zoom={16} />;
}
