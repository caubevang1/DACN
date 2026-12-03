import { Suspense } from "react";
import VenueSearch from "@/components/venue/VenueSearch";

export default function Home() {
  return (
    <main className="flex flex-1 flex-col">
      <div className="mx-auto w-full max-w-7xl px-4 pt-8 lg:px-6">
        <h1 className="text-2xl font-bold tracking-tight">Tìm music box ở Hà Nội</h1>
        <p className="mt-1 text-sm text-zinc-600 dark:text-zinc-400">
          Lọc theo vị trí, số người, giá và giờ chơi. Mỗi mức giá đều kèm nguồn và ngày xác nhận.
        </p>
      </div>
      {/* filters come from the URL, so this renders per request */}
      <Suspense fallback={<p className="mx-auto w-full max-w-7xl px-6 py-6 text-sm text-zinc-500">Đang tải bộ lọc…</p>}>
        <VenueSearch />
      </Suspense>
    </main>
  );
}
