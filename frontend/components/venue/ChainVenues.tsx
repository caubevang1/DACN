"use client";

import { useRouter } from "next/navigation";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { PillGroup } from "@/components/common/PillGroup";
import { LazyVenueMap } from "@/components/map/lazy";
import type { MapPoint } from "@/components/map/VenueMap";
import VenueTile from "@/components/venue/VenueTile";
import { useGeolocation } from "@/hooks/use-geolocation";
import { metersBetween } from "@/lib/geo";
import type { VenueSummary } from "@/lib/types/venue";
import { openState } from "@/lib/venue/format";

/** "Lici Music Box Bạch Mai" in chain "Lici" -> "Bạch Mai": the branch part of the name, for the pins. */
function branchName(name: string, chain: string): string {
  const at = name.toLowerCase().indexOf(chain.toLowerCase());
  const withoutChain = at < 0 ? name : name.slice(0, at) + name.slice(at + chain.length);
  const rest = withoutChain
    .split(/\s+/)
    .filter((w) => w && !/^(music|box|karaoke|-|–|·)$/i.test(w))
    .join(" ");
  return rest || name;
}

type Filter = "all" | "open" | "near";

/** Branches of a chain: a grid with "Tất cả / Đang mở / Gần tôi", then all of them on a map. */
export default function ChainVenues({ chain, venues }: { chain: string; venues: VenueSummary[] }) {
  const router = useRouter();
  const geo = useGeolocation();
  const [filter, setFilter] = useState<Filter>("all");
  const [me, setMe] = useState<{ lat: number; lng: number } | null>(null);

  const points: MapPoint[] = useMemo(
    () =>
      venues
        .filter((v) => v.lat != null && v.lng != null)
        .map((v) => ({
          id: v.id,
          lat: v.lat!,
          lng: v.lng!,
          label: branchName(v.name, chain),
          closed: openState(v) === "CLOSED",
          deal: v.hasPromotion,
        })),
    [venues, chain],
  );
  const slugs = useMemo(() => new Map(venues.map((v) => [v.id, v.slug])), [venues]);

  async function pick(next: Filter) {
    if (next === "near" && !me) {
      const pos = await geo.locate();
      if (!pos) {
        toast.error("Không lấy được vị trí. Hãy cho phép truy cập vị trí rồi thử lại.");
        return;
      }
      setMe({ lat: Number(pos.lat), lng: Number(pos.lng) });
    }
    setFilter(next);
  }

  let shown = venues;
  if (filter === "open") shown = venues.filter((v) => v.openNow);
  if (filter === "near" && me) {
    shown = venues
      .map((v) => ({ ...v, distanceM: v.lat != null && v.lng != null ? Math.round(metersBetween(me.lat, me.lng, v.lat, v.lng)) : null }))
      .sort((a, b) => (a.distanceM ?? Infinity) - (b.distanceM ?? Infinity));
  }

  return (
    <>
      <section aria-labelledby="branches" className="flex flex-col gap-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 id="branches" className="text-[22px] leading-7 font-semibold">
            Các cơ sở
          </h2>
          <PillGroup<Filter>
            label="Lọc cơ sở"
            value={filter}
            onChange={(f) => void pick(f)}
            options={[
              { value: "all", label: "Tất cả" },
              { value: "open", label: "Đang mở" },
              { value: "near", label: geo.locating ? "Đang định vị…" : "Gần tôi" },
            ]}
          />
        </div>
        {shown.length === 0 ? (
          <p className="text-text-secondary">Không có cơ sở nào đang mở lúc này.</p>
        ) : (
          <ul className="grid grid-cols-1 gap-x-6 gap-y-8 sm:grid-cols-2 lg:grid-cols-3">
            {shown.map((v) => (
              <li key={v.id}>
                <VenueTile venue={v} wide hideDistance={filter !== "near"} />
              </li>
            ))}
          </ul>
        )}
      </section>

      {points.length > 0 && (
        <section aria-labelledby="branches-map" className="flex flex-col gap-4">
          <h2 id="branches-map" className="text-[22px] leading-7 font-semibold">
            Các cơ sở trên bản đồ
          </h2>
          <div className="h-[320px] overflow-hidden rounded-card md:h-[440px]">
            <LazyVenueMap points={points} onSelect={(id) => router.push(`/venues/${slugs.get(id)}`)} />
          </div>
        </section>
      )}
    </>
  );
}
