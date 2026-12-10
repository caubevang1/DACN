import { Suspense } from "react";
import { Loading } from "@/components/common/Loading";
import MapSearch from "@/components/search/map/MapSearch";

export default function MapPage() {
  return (
    <main className="flex flex-1 flex-col">
      {/* filters come from the URL, so this renders per request */}
      <Suspense fallback={<Loading className="mx-auto w-full max-w-[1280px] px-12" label="Đang tải bản đồ…" />}>
        <MapSearch />
      </Suspense>
    </main>
  );
}
