"use client";

import { useEffect } from "react";
import type { OwnedVenue } from "@/lib/types/owner";
import { useOwnedVenues } from "./useOwnedVenues";

const KEY = "mb:owner-venue";

/** The venue id in an /owner/venues/{id} path, if any. */
export function venueIdInPath(pathname: string): string | null {
  return /^\/owner\/venues\/(\d+)/.exec(pathname)?.[1] ?? null;
}

function remembered(): string | null {
  try {
    return localStorage.getItem(KEY);
  } catch {
    return null;
  }
}

/**
 * The venue the owner is working on: the one in the path, else the last one opened, else the first.
 * The owner header points its Lịch, Quán, Bài đăng and Thay đổi links at it.
 */
export function useCurrentOwnerVenue(pathname: string): { venues: OwnedVenue[] | null; current: OwnedVenue | null } {
  const venues = useOwnedVenues();
  const inPath = venueIdInPath(pathname);

  useEffect(() => {
    if (!inPath) return;
    try {
      localStorage.setItem(KEY, inPath);
    } catch {
      // storage off: the first venue is used
    }
  }, [inPath]);

  const wanted = inPath ?? remembered();
  const current = venues?.find((v) => String(v.id) === wanted) ?? venues?.[0] ?? null;
  return { venues, current };
}
