"use client";

import { useEffect, useState } from "react";
import { apiRequest } from "@/lib/api/client";
import { hanoiToday, type Availability } from "@/lib/types/booking";
import { freeStarts } from "./slots";

const EVENING = "17:00";
const LIMIT = 24;
const cache = new Map<string, Promise<string[]>>();

/**
 * Tonight's free start times at a venue (from 17:00, or now if later); null while loading. One request per venue
 * and day, shared by the parts of a page that show them.
 */
export function useTonightSlots(slug: string): string[] | null {
  const today = hanoiToday();
  const key = `${slug}:${today}`;
  const [result, setResult] = useState<{ key: string; slots: string[] } | null>(null);

  useEffect(() => {
    let live = true;
    let request = cache.get(key);
    if (!request) {
      const from = Math.max(Date.now(), Date.parse(`${today}T${EVENING}:00+07:00`));
      request = apiRequest<Availability>(`/venues/${slug}/availability?date=${today}`)
        .then((grid) => (grid.bookable ? freeStarts(grid, from, LIMIT) : []))
        .catch(() => {
          cache.delete(key);
          return [];
        });
      cache.set(key, request);
    }
    request.then((slots) => live && setResult({ key, slots }));
    return () => {
      live = false;
    };
  }, [key, slug, today]);

  return result?.key === key ? result.slots : null;
}
