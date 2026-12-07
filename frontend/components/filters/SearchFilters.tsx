"use client";

import { useState } from "react";
import { apiRequest } from "@/lib/api/client";
import type { ParseResult, SearchIntent } from "@/lib/types/search";
import type { WardCount } from "@/lib/types/venue";

type Props = {
  params: URLSearchParams;
  wards: WardCount[];
  onApply: (next: URLSearchParams) => void;
  /** Last sentence search; kept by the parent because this form remounts on every URL change. */
  intent: SearchIntent | null;
  onIntent: (intent: SearchIntent | null) => void;
};

const inputClass =
  "w-full rounded-lg border border-zinc-300 bg-transparent px-3 py-2 text-sm outline-none focus:border-zinc-900 dark:border-zinc-700 dark:focus:border-zinc-100";

/** Filter keys stored in the URL. Prices are entered in thousands, stored in VND. */
const FILTER_KEYS = ["q", "ward", "people", "minPrice", "maxPrice", "date", "from", "to", "openNow", "sort"];

/** Location keys kept across searches. */
const POINT_KEYS = ["lat", "lng", "radiusKm"];

export default function SearchFilters({ params, wards, onApply, intent: lastIntent, onIntent }: Props) {
  const [locating, setLocating] = useState(false);
  const [parsing, setParsing] = useState(false);
  const [geoError, setGeoError] = useState<string | null>(null);
  const hasPoint = params.has("lat") && params.has("lng");
  // chips still in effect (the user may have changed a filter by hand since)
  const chips = lastIntent ? lastIntent.result.understood.filter((c) => c.keys.some((k) => params.has(k))) : [];
  const lastQ = lastIntent?.result.filters.q;
  const keyword = lastQ && params.get("q") === lastQ ? lastQ : null;
  const intent = chips.length > 0 || keyword ? lastIntent : null;

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    const typed = String(form.get("q") ?? "").trim();
    if (typed && typed !== (intent ? intent.text : (params.get("q") ?? ""))) {
      await searchSentence(typed);
      return;
    }
    if (!typed) onIntent(null);
    const next = new URLSearchParams();
    for (const key of POINT_KEYS) {
      const v = params.get(key);
      if (v) next.set(key, v);
    }
    for (const key of FILTER_KEYS) {
      let v = String(form.get(key) ?? "").trim();
      // the box shows the sentence; the URL keeps what is left of it as keywords
      if (key === "q" && intent && typed === intent.text) v = params.get("q") ?? "";
      if (!v) continue;
      if (key === "minPrice" || key === "maxPrice") v = String(Math.round(Number(v) * 1000));
      next.set(key, v);
    }
    if (next.has("from") !== next.has("to")) {
      next.delete("from");
      next.delete("to");
    }
    if (!next.has("from")) next.delete("date");
    const radius = String(form.get("radiusKm") ?? "");
    if (hasPoint && radius) next.set("radiusKm", radius);
    onApply(next);
  }

  /** Sentence or name: rules/AI on the server turn it into the usual filters, which replace the current ones. */
  async function searchSentence(text: string) {
    setParsing(true);
    let result: ParseResult;
    try {
      result = await apiRequest<ParseResult>(`/search/parse?text=${encodeURIComponent(text.slice(0, 200))}`);
    } catch {
      result = { filters: { q: text } as ParseResult["filters"], understood: [], method: "KEYWORD" };
    }
    setParsing(false);
    const f = result.filters;
    const next = new URLSearchParams();
    for (const key of POINT_KEYS) {
      const v = params.get(key);
      if (v) next.set(key, v);
    }
    const values: Record<string, unknown> = { ...f, nearMe: undefined };
    for (const key of FILTER_KEYS) {
      const v = values[key];
      if (v !== null && v !== undefined && v !== false && v !== "") next.set(key, String(v));
    }
    const plainName = result.understood.length === 0 && result.method === "KEYWORD" && f.q === text;
    onIntent(plainName ? null : { text, result });
    if (f.nearMe && !next.has("lat")) {
      locate(next);
      return;
    }
    onApply(next);
  }

  function locate(base: URLSearchParams = params) {
    if (!navigator.geolocation) {
      setGeoError("Trình duyệt không hỗ trợ định vị");
      if (base !== params) onApply(base);
      return;
    }
    setLocating(true);
    setGeoError(null);
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setLocating(false);
        const next = new URLSearchParams(base);
        next.set("lat", pos.coords.latitude.toFixed(5));
        next.set("lng", pos.coords.longitude.toFixed(5));
        if (!next.has("radiusKm")) next.set("radiusKm", "3");
        next.delete("page");
        onApply(next);
      },
      () => {
        setLocating(false);
        setGeoError("Không lấy được vị trí. Hãy cho phép truy cập vị trí rồi thử lại.");
        if (base !== params) onApply(base);
      },
      { enableHighAccuracy: false, timeout: 10000, maximumAge: 60000 },
    );
  }

  function removeChip(keys: string[]) {
    const next = new URLSearchParams(params);
    keys.forEach((k) => next.delete(k));
    next.delete("page");
    if (keys.includes("lat") && next.get("sort") === "distance") next.delete("sort");
    onApply(next);
  }

  function clearLocation() {
    const next = new URLSearchParams(params);
    ["lat", "lng", "radiusKm", "page"].forEach((k) => next.delete(k));
    if (next.get("sort") === "distance") next.delete("sort");
    onApply(next);
  }

  const kPrice = (key: string) => {
    const v = params.get(key);
    return v ? String(Number(v) / 1000) : "";
  };

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-3" aria-label="Bộ lọc tìm quán">
      <div className="flex gap-2">
        <input
          name="q"
          type="search"
          maxLength={200}
          defaultValue={intent ? intent.text : (params.get("q") ?? "")}
          placeholder="Tên quán hoặc câu như: 6 người dưới 200k ở Cầu Giấy tối nay"
          aria-label="Tên quán hoặc câu tìm kiếm"
          className={inputClass}
        />
        <button
          type="submit"
          disabled={parsing}
          className="shrink-0 rounded-lg bg-zinc-900 px-4 py-2 text-sm font-semibold text-white hover:bg-zinc-700 disabled:opacity-60 dark:bg-zinc-100 dark:text-zinc-900"
        >
          {parsing ? "Đang hiểu…" : "Tìm"}
        </button>
      </div>

      {intent && (
        <div className="flex flex-wrap items-center gap-1.5 text-sm" aria-live="polite">
          <span className="text-zinc-500">Đã hiểu:</span>
          {chips.map((c) => (
            <span key={c.label} className="inline-flex items-center gap-1 rounded-full bg-zinc-100 py-0.5 pl-2.5 pr-1 dark:bg-zinc-800">
              {c.label}
              <button
                type="button"
                onClick={() => removeChip(c.keys)}
                aria-label={`Bỏ bộ lọc ${c.label}`}
                className="rounded-full px-1.5 text-zinc-500 hover:bg-zinc-200 hover:text-zinc-900 dark:hover:bg-zinc-700 dark:hover:text-zinc-100"
              >
                ×
              </button>
            </span>
          ))}
          {keyword && (
            <span className="inline-flex items-center gap-1 rounded-full border border-dashed border-zinc-300 py-0.5 pl-2.5 pr-1 dark:border-zinc-700">
              từ khóa “{keyword}”
              <button
                type="button"
                onClick={() => removeChip(["q"])}
                aria-label="Bỏ từ khóa"
                className="rounded-full px-1.5 text-zinc-500 hover:bg-zinc-200 hover:text-zinc-900 dark:hover:bg-zinc-700 dark:hover:text-zinc-100"
              >
                ×
              </button>
            </span>
          )}
          <span className="text-xs text-zinc-500">
            {intent.result.method === "AI" ? "(nhờ AI)" : intent.result.method === "KEYWORD" ? "(phần còn lại tìm theo từ khóa)" : ""}
          </span>
        </div>
      )}

      <div className="flex flex-wrap items-center gap-2 text-sm">
        {hasPoint ? (
          <>
            <span className="text-zinc-600 dark:text-zinc-400">Quanh vị trí của bạn trong</span>
            <select name="radiusKm" defaultValue={params.get("radiusKm") ?? "3"} className="rounded-lg border border-zinc-300 bg-transparent px-2 py-1 dark:border-zinc-700" aria-label="Bán kính">
              {["1", "2", "3", "5", "10", "20"].map((r) => (
                <option key={r} value={r}>
                  {r} km
                </option>
              ))}
            </select>
            <button type="button" onClick={clearLocation} className="text-zinc-500 underline">
              Bỏ vị trí
            </button>
          </>
        ) : (
          <button
            type="button"
            onClick={() => locate()}
            disabled={locating}
            className="rounded-lg border border-zinc-300 px-3 py-1.5 font-medium hover:bg-zinc-50 disabled:opacity-60 dark:border-zinc-700 dark:hover:bg-zinc-900"
          >
            {locating ? "Đang định vị…" : "📍 Gần tôi"}
          </button>
        )}
        {geoError && <span className="text-red-600 dark:text-red-400">{geoError}</span>}
      </div>

      <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
        <label className="flex flex-col gap-1 text-xs text-zinc-500">
          Phường
          <select name="ward" defaultValue={params.get("ward") ?? ""} className={inputClass}>
            <option value="">Tất cả</option>
            {wards.map((w) => (
              <option key={w.ward} value={w.ward}>
                {w.ward} ({w.venues})
              </option>
            ))}
          </select>
        </label>
        <label className="flex flex-col gap-1 text-xs text-zinc-500">
          Số người
          <input name="people" type="number" min={1} max={50} defaultValue={params.get("people") ?? ""} className={inputClass} />
        </label>
        <label className="flex flex-col gap-1 text-xs text-zinc-500">
          Giá từ (nghìn/giờ)
          <input name="minPrice" type="number" min={0} step={5} defaultValue={kPrice("minPrice")} className={inputClass} />
        </label>
        <label className="flex flex-col gap-1 text-xs text-zinc-500">
          Giá đến (nghìn/giờ)
          <input name="maxPrice" type="number" min={0} step={5} defaultValue={kPrice("maxPrice")} className={inputClass} />
        </label>
      </div>

      <div className="grid grid-cols-3 gap-2">
        <label className="flex flex-col gap-1 text-xs text-zinc-500">
          Ngày
          <input name="date" type="date" defaultValue={params.get("date") ?? ""} className={inputClass} />
        </label>
        <label className="flex flex-col gap-1 text-xs text-zinc-500">
          Từ giờ
          <input name="from" type="time" step={1800} defaultValue={params.get("from") ?? ""} className={inputClass} />
        </label>
        <label className="flex flex-col gap-1 text-xs text-zinc-500">
          Đến giờ
          <input name="to" type="time" step={1800} defaultValue={params.get("to") ?? ""} className={inputClass} />
        </label>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-3">
        <label className="flex items-center gap-2 text-sm">
          <input name="openNow" type="checkbox" value="true" defaultChecked={params.get("openNow") === "true"} />
          Đang mở cửa
        </label>
        <div className="flex items-center gap-2">
          <select name="sort" defaultValue={params.get("sort") ?? ""} aria-label="Sắp xếp" className="rounded-lg border border-zinc-300 bg-transparent px-2 py-2 text-sm dark:border-zinc-700">
            <option value="">Sắp xếp: phù hợp nhất</option>
            {hasPoint && <option value="distance">Gần nhất</option>}
            <option value="price">Giá thấp nhất</option>
            <option value="name">Tên A–Z</option>
          </select>
          <button
            type="submit"
            className="rounded-lg border border-zinc-300 px-4 py-2 text-sm font-semibold hover:bg-zinc-50 dark:border-zinc-700 dark:hover:bg-zinc-900"
          >
            Lọc
          </button>
        </div>
      </div>
      <p className="text-xs text-zinc-500">
        Khung giờ qua nửa đêm (vd 23:00 – 01:00) tính sang ngày hôm sau. Lọc số người và giá chỉ áp dụng cho quán đã có bảng giá.
      </p>
    </form>
  );
}
