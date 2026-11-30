"use client";

import { useEffect, useState } from "react";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { AdminVenuePage, AdminVenueRow } from "@/lib/types/admin";

/** Ô tìm quán theo tên (không dấu cũng được) rồi chọn một quán. */
export default function VenuePicker({
  value,
  onChange,
  disabled,
}: {
  value: AdminVenueRow | null;
  onChange: (v: AdminVenueRow | null) => void;
  disabled?: boolean;
}) {
  const { authRequest } = useAuth();
  const [q, setQ] = useState("");
  const [results, setResults] = useState<{ q: string; items: AdminVenueRow[] }>({ q: "", items: [] });

  useEffect(() => {
    const term = q.trim();
    if (term.length < 2) return;
    let cancelled = false;
    const t = setTimeout(() => {
      authRequest<AdminVenuePage>(`/admin/venues?q=${encodeURIComponent(term)}&size=8`)
        .then((page) => !cancelled && setResults({ q: term, items: page.items.filter((v) => v.status !== "MERGED") }))
        .catch(() => {});
    }, 250);
    return () => {
      cancelled = true;
      clearTimeout(t);
    };
  }, [authRequest, q]);

  if (value) {
    return (
      <div className="flex items-center justify-between gap-3 rounded-lg border border-zinc-300 px-3 py-2 text-sm dark:border-zinc-700">
        <span>
          <span className="font-medium">{value.name}</span>
          <span className="ml-2 text-zinc-500">{value.ward ?? value.slug}</span>
        </span>
        {!disabled && (
          <button type="button" onClick={() => onChange(null)} className="text-zinc-500 underline">
            Đổi quán
          </button>
        )}
      </div>
    );
  }

  const shown = q.trim().length >= 2 && results.q === q.trim() ? results.items : [];
  return (
    <div className="relative">
      <input
        type="search"
        value={q}
        onChange={(e) => setQ(e.target.value)}
        placeholder="Gõ tên quán, ví dụ lici, man mat…"
        aria-label="Tìm quán"
        disabled={disabled}
        className="w-full rounded-lg border border-zinc-300 bg-transparent px-3 py-2 text-sm dark:border-zinc-700"
      />
      {shown.length > 0 && (
        <ul className="absolute z-10 mt-1 max-h-72 w-full overflow-auto rounded-lg border border-zinc-200 bg-white shadow-lg dark:border-zinc-700 dark:bg-zinc-900">
          {shown.map((v) => (
            <li key={v.id}>
              <button
                type="button"
                onClick={() => {
                  onChange(v);
                  setQ("");
                }}
                className="flex w-full justify-between gap-3 px-3 py-2 text-left text-sm hover:bg-zinc-100 dark:hover:bg-zinc-800"
              >
                <span className="font-medium">{v.name}</span>
                <span className="text-zinc-500">{v.ward ?? ""}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
