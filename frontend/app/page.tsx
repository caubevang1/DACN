import { Suspense } from "react";
import { Loading } from "@/components/common/Loading";
import HomeSearch from "@/components/search/HomeSearch";

export default function Home() {
  return (
    <main className="flex flex-1 flex-col">
      {/* filters come from the URL, so this renders per request */}
      <Suspense fallback={<Loading className="mx-auto w-full max-w-[1376px] px-8" label="Đang tải bộ lọc…" />}>
        <HomeSearch />
      </Suspense>
    </main>
  );
}
