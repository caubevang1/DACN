"use client";

import { useEffect, useEffectEvent, useRef, useState } from "react";
import { toast } from "sonner";
import { apiRequest } from "@/lib/api/client";
import { FILTER_KEYS, POINT_KEYS, TAB_KEYS, hasPoint, without } from "@/lib/search/params";
import type { ParseResult, SearchFilters, SearchIntent } from "@/lib/types/search";

type Options = {
  params: URLSearchParams;
  /** last sentence search, kept by the caller so it survives URL changes */
  intent: SearchIntent | null;
  onIntent: (intent: SearchIntent | null) => void;
  onApply: (next: URLSearchParams) => void;
  /** the sentence asked for "near me": locate, then apply on top of `base` */
  onNearMe: (base: URLSearchParams) => void;
};

/** A short pause searches what the rules understand; a longer one brings in the AI for the rest. */
const PAUSE_MS = 400;
const LONG_PAUSE_MS = 1000;

/**
 * Name or sentence search, as the user types. A sentence goes to /search/parse (rules, then AI); its filters
 * replace those of the previous sentence and leave the ones picked by hand.
 */
export function useSentenceSearch({ params, intent: lastIntent, onIntent, onApply, onNearMe }: Options) {
  // URL keys the last sentence set and that still hold its values (the user may have changed a filter by hand since)
  const set = lastIntent ? lastIntent.result.understood.flatMap((c) => c.keys).filter((k) => setBy(lastIntent.result.filters, params, k)) : [];
  const lastQ = lastIntent?.result.filters.q;
  const keyword = lastQ && params.get("q") === lastQ ? lastQ : null;
  const intent = set.length > 0 || keyword ? lastIntent : null;
  const shown = intent ? intent.text : (params.get("q") ?? "");

  const [text, setText] = useState(shown);
  const [parsing, setParsing] = useState(false);
  /** the text the current search was made from */
  const [applied, setApplied] = useState(shown);
  const inFlight = useRef<AbortController | null>(null);

  // the search changed elsewhere (a filter removed, back button): show its text. A change made from this box
  // is left alone, the user may already be typing further.
  const [synced, setSynced] = useState(shown);
  if (synced !== shown) {
    setSynced(shown);
    if (shown !== applied) {
      setText(shown);
      setApplied(shown);
    }
  }

  const typed = text.trim();

  /** `settled`: the user stopped (long pause or Enter), so the AI and the location prompt are allowed. */
  async function search(settled: boolean) {
    if (typed === applied) return;
    inFlight.current?.abort();
    if (!typed) {
      setApplied("");
      onIntent(null);
      onApply(without(params, ["q", ...set]));
      return;
    }
    const controller = new AbortController();
    inFlight.current = controller;
    if (settled) setParsing(true);
    let result: ParseResult;
    try {
      result = await apiRequest<ParseResult>(`/search/parse?text=${encodeURIComponent(typed.slice(0, 200))}&ai=${settled}`, {
        signal: controller.signal,
      });
    } catch {
      if (controller.signal.aborted || !settled) return;
      toast.warning("Chưa hiểu được câu tìm, đã tìm theo từ khóa. Bạn có thể chọn bộ lọc bằng tay.");
      result = { filters: { q: typed } as SearchFilters, understood: [], method: "KEYWORD", partial: false };
    } finally {
      if (inFlight.current === controller) setParsing(false);
    }
    if (controller.signal.aborted) return;

    const next = withSentence(without(params, ["q", ...set]), result.filters);
    const locate = Boolean(result.filters.nearMe) && !hasPoint(next);
    if (!settled && (result.partial || locate)) return; // the long pause takes it from here

    const plainName = result.understood.length === 0 && result.method === "KEYWORD" && result.filters.q === typed;
    setApplied(typed);
    onIntent(plainName ? null : { text: typed, result });
    if (locate) onNearMe(next);
    else onApply(next);
  }

  const onPause = useEffectEvent((settled: boolean) => void search(settled));
  useEffect(() => {
    const short = setTimeout(() => onPause(false), PAUSE_MS);
    const long = setTimeout(() => onPause(true), LONG_PAUSE_MS);
    return () => {
      clearTimeout(short);
      clearTimeout(long);
      inFlight.current?.abort();
    };
  }, [typed]);

  function submit(e?: React.FormEvent) {
    e?.preventDefault();
    void search(true);
  }

  return { text, setText, submit, parsing, viaAi: intent?.result.method === "AI" };
}

/** Whether URL key `key` still holds the value the sentence gave it. */
function setBy(f: SearchFilters, p: URLSearchParams, key: string): boolean {
  if ((POINT_KEYS as readonly string[]).includes(key)) return Boolean(f.nearMe) && p.has(key);
  const value = f[key as keyof SearchFilters];
  const now = p.getAll(key);
  return value != null && now.length === 1 && now[0] === String(value);
}

/** Filters that only make sense together: the sentence replaces the whole group. */
const GROUPS: (keyof SearchFilters)[][] = [
  ["date", "from", "to"],
  ["minPrice", "maxPrice"],
];

/** `base` with the sentence's filters on top; a sentence about opening or distance also replaces the tab. */
function withSentence(base: URLSearchParams, f: SearchFilters): URLSearchParams {
  let next = base;
  for (const group of GROUPS) if (group.some((k) => f[k] != null)) next = without(next, group);
  if (f.openNow || f.nearMe) next = without(next, f.nearMe && hasPoint(next) ? TAB_KEYS.filter((k) => !(POINT_KEYS as readonly string[]).includes(k)) : TAB_KEYS);
  else next = without(next, []);
  for (const key of FILTER_KEYS) {
    const v = f[key];
    if (v != null && v !== false && v !== "") next.set(key, String(v));
  }
  return next;
}
