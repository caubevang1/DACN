/**
 * The tabs above the results. One is on at a time; each stands for one condition in the URL (TAB_KEYS), and the
 * filters (ward, price, group size…) apply inside whichever tab is on.
 */
import { TAB_KEYS, hasPoint, onlySaved, without } from "./params";

export type SearchTab = "all" | "near" | "open" | "deals" | "saved";

/** A sentence can set two conditions ("gần tôi, đang mở"): both filter, the first one here is the tab shown. */
export function currentTab(p: URLSearchParams): SearchTab {
  if (hasPoint(p)) return "near";
  if (p.get("openNow") === "true") return "open";
  if (p.get("promotion") === "true") return "deals";
  if (onlySaved(p)) return "saved";
  return "all";
}

/** The same search on another tab, filters kept. "near" is not here: it needs the user's position first. */
export function withTab(p: URLSearchParams, tab: Exclude<SearchTab, "near">): URLSearchParams {
  const next = without(p, TAB_KEYS);
  if (tab === "open") next.set("openNow", "true");
  if (tab === "deals") next.set("promotion", "true");
  if (tab === "saved") next.set("saved", "true");
  return next;
}
