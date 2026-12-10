import { Skeleton } from "@/components/ui/skeleton";

/** Shown while a Leaflet map (browser-only) loads. */
export default function MapPlaceholder() {
  return <Skeleton className="h-full w-full rounded-none bg-muted" aria-label="Đang tải bản đồ" />;
}
