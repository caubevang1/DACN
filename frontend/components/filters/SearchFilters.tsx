"use client";

import { useState } from "react";
import type { WardCount } from "@/lib/types/venue";

type Props = {
  params: URLSearchParams;
  wards: WardCount[];
  onApply: (next: URLSearchParams) => void;
};

const inputClass =
  "w-full rounded-lg border border-zinc-300 bg-transparent px-3 py-2 text-sm outline-none focus:border-zinc-900 dark:border-zinc-700 dark:focus:border-zinc-100";

/** Filter keys stored in the URL. Prices are entered in thousands, stored in VND. */
const FILTER_KEYS = ["q", "ward", "people", "minPrice", "maxPrice", "date", "from", "to", "openNow", "sort"];

export default function SearchFilters({ params, wards, onApply }: Props) {
  const [locating, setLocating] = useState(false);
  const [geoError, setGeoError] = useState<string | null>(null);
  const hasPoint = params.has("lat") && params.has("lng");

  function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    const next = new URLSearchParams();
    for (const key of ["lat", "lng", "radiusKm"]) {
      const v = params.get(key);
      if (v) next.set(key, v);
    }
    for (const key of FILTER_KEYS) {
      let v = String(form.get(key) ?? "").trim();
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

  function locate() {
    if (!navigator.geolocation) {
      setGeoError("Trình duyệt không hỗ trợ định vị");
      return;
    }
    setLocating(true);
    setGeoError(null);
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setLocating(false);
        const next = new URLSearchParams(params);
        next.set("lat", pos.coords.latitude.toFixed(5));
        next.set("lng", pos.coords.longitude.toFixed(5));
        if (!next.has("radiusKm")) next.set("radiusKm", "3");
        next.delete("page");
        onApply(next);
      },
      () => {
        setLocating(false);
        setGeoError("Không lấy được vị trí. Hãy cho phép truy cập vị trí rồi thử lại.");
      },
      { enableHighAccuracy: false, timeout: 10000, maximumAge: 60000 },
    );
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
      <input
        name="q"
        type="search"
        defaultValue={params.get("q") ?? ""}
        placeholder="Tên quán hoặc địa chỉ…"
        aria-label="Tên quán hoặc địa chỉ"
        className={inputClass}
      />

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
            onClick={locate}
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
            className="rounded-lg bg-zinc-900 px-4 py-2 text-sm font-semibold text-white hover:bg-zinc-700 dark:bg-zinc-100 dark:text-zinc-900"
          >
            Tìm
          </button>
        </div>
      </div>
      <p className="text-xs text-zinc-500">
        Khung giờ qua nửa đêm (vd 23:00 – 01:00) tính sang ngày hôm sau. Lọc số người và giá chỉ áp dụng cho quán đã có bảng giá.
      </p>
    </form>
  );
}
