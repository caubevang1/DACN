import { cacheLife, cacheTag } from "next/cache";
import type { ChainDetail, MergedVenue, VenueDetail } from "@/lib/types/venue";

/**
 * Dùng trong Server Component: gọi thẳng API Server (không qua rewrite /api của Next.js).
 * Hàm có cache chỉ trả dữ liệu hoặc null (404); nơi gọi quyết định notFound()/redirect.
 */
const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

async function getJsonOrNull<T>(path: string): Promise<T | null> {
  const res = await fetch(`${BACKEND_URL}/api${path}`, { headers: { Accept: "application/json" } });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`API ${path} trả về ${res.status}`);
  return (await res.json()) as T;
}

/** Chi tiết quán; dữ liệu quán ít đổi nên giữ cache vài phút, gắn tag để làm mới khi quán được cập nhật. */
export async function getVenue(slug: string): Promise<VenueDetail | MergedVenue | null> {
  "use cache";
  cacheLife("minutes");
  cacheTag(`venue-${slug}`);
  return getJsonOrNull(`/venues/${encodeURIComponent(slug)}`);
}

export async function getChain(slug: string): Promise<ChainDetail | null> {
  "use cache";
  cacheLife("minutes");
  cacheTag(`chain-${slug}`);
  return getJsonOrNull(`/chains/${encodeURIComponent(slug)}`);
}
