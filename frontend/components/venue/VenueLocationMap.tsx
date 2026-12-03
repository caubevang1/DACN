"use client";

import LazyVenueMap from "@/components/map/LazyVenueMap";

/** Small single-venue map on the detail page. */
export default function VenueLocationMap(props: { id: number; slug: string; name: string; lat: number; lng: number }) {
  return <LazyVenueMap points={[props]} selectedId={props.id} zoom={16} />;
}
