import { cacheLife, cacheTag } from "next/cache";
import type { ChainDetail, MergedVenue, VenueDetail } from "@/lib/types/venue";

/** For Server Components: calls the API server directly (not via the /api rewrite). Cached functions return data or null (404); callers decide notFound()/redirect. */
const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";

async function getJsonOrNull<T>(path: string): Promise<T | null> {
  const res = await fetch(`${BACKEND_URL}/api${path}`, { headers: { Accept: "application/json" } });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`API ${path} trả về ${res.status}`);
  return (await res.json()) as T;
}

/** Venue detail, cached for a few minutes and tagged for revalidation on update. */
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
