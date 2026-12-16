/**
 * Search filters as they live in the URL (the /api/venues query). Pure helpers, no React.
 * Prices are VND in the URL and thousands in the form.
 */
import { addDays, dayLabel, hanoiToday } from "@/lib/types/booking";

export const FILTER_KEYS = ["q", "ward", "people", "minPrice", "maxPrice", "date", "from", "to", "openNow", "sort"] as const;
/** The user's position and search radius. */
export const POINT_KEYS = ["lat", "lng", "radiusKm"] as const;
/** Conditions that belong to the tabs (see tabs.ts), not to the filters. */
export const TAB_KEYS = ["openNow", "promotion", "saved", ...POINT_KEYS] as const;
/** Map viewport ("search as the map moves"); never combined with a point. */
export const BOUNDS_KEYS = ["north", "south", "east", "west"] as const;

export const DEFAULT_RADIUS_KM = 3;

export type Sort = "" | "distance" | "price" | "name";

export const SORT_LABEL: Record<Sort, string> = {
  "": "Phù hợp nhất",
  distance: "Gần nhất",
  price: "Giá thấp nhất",
  name: "Tên A–Z",
};

/** Everything the filter panel edits (not the search text nor the tab, which have their own controls). */
export type Draft = {
  /** any of these; empty = everywhere */
  wards: string[];
  people: number | null;
  /** thousands of VND */
  minPrice: string;
  maxPrice: string;
  date: string;
  from: string;
  to: string;
  availableOnly: boolean;
  overnight: boolean;
  /** chain slug, from a link; the panel can only clear it */
  chain: string;
  sort: Sort;
};

/** URL keys a draft owns. */
const DRAFT_KEYS = ["ward", "people", "minPrice", "maxPrice", "date", "from", "to", "availableOnly", "overnight", "chain", "sort"] as const;

const k = (v: string | null) => (v ? String(Number(v) / 1000) : "");

export function draftFromParams(p: URLSearchParams): Draft {
  const people = p.get("people");
  return {
    wards: p.getAll("ward"),
    people: people ? Number(people) : null,
    minPrice: k(p.get("minPrice")),
    maxPrice: k(p.get("maxPrice")),
    date: p.get("date") ?? "",
    from: p.get("from") ?? "",
    to: p.get("to") ?? "",
    availableOnly: p.get("availableOnly") !== "false",
    overnight: p.get("overnight") === "true",
    chain: p.get("chain") ?? "",
    sort: (p.get("sort") ?? "") as Sort,
  };
}

/** The URL for a draft on top of `base` (text, tab and map area kept). A time window needs both ends; a date needs a time window. */
export function paramsFromDraft(base: URLSearchParams, d: Draft): URLSearchParams {
  const next = without(base, DRAFT_KEYS);
  for (const ward of d.wards) next.append("ward", ward);
  if (d.people) next.set("people", String(d.people));
  const vnd = (v: string) => String(Math.round(Number(v) * 1000));
  if (d.minPrice.trim()) next.set("minPrice", vnd(d.minPrice));
  if (d.maxPrice.trim()) next.set("maxPrice", vnd(d.maxPrice));
  if (d.from && d.to) {
    next.set("from", d.from);
    next.set("to", d.to);
    if (!d.availableOnly) next.set("availableOnly", "false");
    if (d.date) next.set("date", d.date);
  }
  if (d.overnight) next.set("overnight", "true");
  if (d.chain) next.set("chain", d.chain);
  if (d.sort && (d.sort !== "distance" || hasPoint(next))) next.set("sort", d.sort);
  return next;
}

export const EMPTY_DRAFT: Draft = {
  wards: [],
  people: null,
  minPrice: "",
  maxPrice: "",
  date: "",
  from: "",
  to: "",
  availableOnly: true,
  overnight: false,
  chain: "",
  sort: "",
};

export function hasPoint(p: URLSearchParams): boolean {
  return p.has("lat") && p.has("lng");
}

/** The "Yêu thích" tab: only venues the signed-in user saved. */
export function onlySaved(p: URLSearchParams): boolean {
  return p.get("saved") === "true";
}

export function hasBounds(p: URLSearchParams): boolean {
  return BOUNDS_KEYS.every((key) => p.has(key));
}

/** Number shown on the "Bộ lọc" button: filters set in the panel (sort, the text and the tab excluded). */
export function activeFilterCount(p: URLSearchParams): number {
  return filterChips(without(p, TAB_KEYS)).length;
}

/** "Cầu Giấy", "Cầu Giấy, Láng" or "Cầu Giấy +2"; null when no ward is chosen. */
function wardsLabel(p: URLSearchParams): string | null {
  const wards = p.getAll("ward");
  if (wards.length === 0) return null;
  return wards.length <= 2 ? wards.join(", ") : `${wards[0]} +${wards.length - 1}`;
}

export type FilterChipInfo = { label: string; keys: string[] };

/** One chip per active condition, the tab's included, with the URL keys that removing it clears. */
export function filterChips(p: URLSearchParams): FilterChipInfo[] {
  const chips: FilterChipInfo[] = [];
  const wards = wardsLabel(p);
  if (wards) chips.push({ label: wards, keys: ["ward"] });
  const people = p.get("people");
  if (people) chips.push({ label: `${people} người`, keys: ["people"] });
  const min = p.get("minPrice");
  const max = p.get("maxPrice");
  if (min || max) {
    const label = min && max ? `${k(min)}k – ${k(max)}k/giờ` : max ? `dưới ${k(max)}k/giờ` : `từ ${k(min)}k/giờ`;
    chips.push({ label, keys: ["minPrice", "maxPrice"] });
  }
  const from = p.get("from");
  const to = p.get("to");
  if (from && to) {
    const date = p.get("date");
    chips.push({ label: `${date ? `${dateLabel(date)} ` : ""}${from}–${to}`, keys: ["date", "from", "to", "availableOnly"] });
  }
  if (p.get("openNow") === "true") chips.push({ label: "Đang mở cửa", keys: ["openNow"] });
  if (p.get("promotion") === "true") chips.push({ label: "Có ưu đãi", keys: ["promotion"] });
  if (onlySaved(p)) chips.push({ label: "Quán yêu thích", keys: ["saved"] });
  if (p.get("overnight") === "true") chips.push({ label: "Mở qua đêm", keys: ["overnight"] });
  const chain = p.get("chain");
  if (chain) chips.push({ label: `Chuỗi ${chain}`, keys: ["chain"] });
  if (hasPoint(p)) chips.push({ label: `Trong ${p.get("radiusKm") ?? DEFAULT_RADIUS_KM} km`, keys: [...POINT_KEYS] });
  return chips;
}

/** Copy of `p` without `keys` (and without a distance sort once the position is gone). */
export function without(p: URLSearchParams, keys: readonly string[]): URLSearchParams {
  const next = new URLSearchParams(p);
  keys.forEach((key) => next.delete(key));
  next.delete("page");
  if (!hasPoint(next) && next.get("sort") === "distance") next.delete("sort");
  return next;
}

/**
 * The result sentence after the count: "quán ở Cầu Giấy còn phòng cho 6 người tối nay".
 * Built from what is filtered, in the order area, group size, time.
 */
export function resultPhrase(p: URLSearchParams): string {
  const parts = [onlySaved(p) ? "quán yêu thích" : "quán"];
  const wards = p.getAll("ward");
  if (p.get("promotion") === "true") parts.push("có ưu đãi");
  if (wards.length > 0) parts.push(wards.length <= 2 ? `ở ${wards.join(", ")}` : `ở ${wards.length} phường`);
  if (hasPoint(p)) parts.push(`trong ${p.get("radiusKm") ?? DEFAULT_RADIUS_KM} km quanh bạn`);
  else if (hasBounds(p) && wards.length === 0) parts.push("trong khu vực bản đồ");
  const people = p.get("people");
  const from = p.get("from");
  const to = p.get("to");
  if (from && to && p.get("availableOnly") !== "false") {
    parts.push(people ? `còn phòng cho ${people} người` : "còn phòng");
  } else {
    if (people) parts.push(`có phòng cho ${people} người`);
    if (from && to) parts.push("mở cửa");
  }
  if (from && to) {
    const date = p.get("date");
    parts.push(`${date && date !== hanoiToday() ? dateLabel(date).toLowerCase() : "hôm nay"} ${from}–${to}`);
  } else if (p.get("openNow") === "true") parts.push("đang mở cửa");
  return parts.join(" ");
}

/** "Hôm nay", "Ngày mai" or "T5, 10/12". */
export function dateLabel(day: string): string {
  const today = hanoiToday();
  if (day === today) return "Hôm nay";
  if (day === addDays(today, 1)) return "Ngày mai";
  return dayLabel(day);
}

/** "00:00" … "23:30" */
export const HALF_HOURS: string[] = Array.from({ length: 48 }, (_, i) => `${String(Math.floor(i / 2)).padStart(2, "0")}:${i % 2 ? "30" : "00"}`);
