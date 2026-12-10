/**
 * Where to go after login (?next=/path). Internal paths only, to prevent open redirects: the value is parsed the
 * way the browser will, which drops tabs and reads "\" as "/", so "/<tab>/evil.com" is seen as another site.
 */
export function nextPathFromLocation(fallback = "/"): string {
  if (typeof window === "undefined") return fallback;
  const next = new URLSearchParams(window.location.search).get("next");
  return (next && internalPath(next, window.location.origin)) || fallback;
}

function internalPath(next: string, origin: string): string | null {
  if (!next.startsWith("/") || !URL.canParse(next, origin)) return null;
  const url = new URL(next, origin);
  // "/.//evil.com" stays on this origin but its path alone would read as another site
  if (url.origin !== origin || url.pathname.startsWith("//")) return null;
  return url.pathname + url.search + url.hash;
}
