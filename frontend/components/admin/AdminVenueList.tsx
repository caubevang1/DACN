"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import JobTrigger from "@/components/admin/JobTrigger";
import VenueImport from "@/components/admin/VenueImport";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { type AdminVenuePage, STATUS_LABEL, type VenueStatus } from "@/lib/types/admin";

const PAGE_SIZE = 50;

type Query = { q: string; status: string; page: number; reload: number };
type Result = { key: string; data?: AdminVenuePage; error?: string };

const STATUS_STYLE: Record<VenueStatus, string> = {
  ACTIVE: "bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300",
  HIDDEN: "bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-400",
  CLOSED: "bg-red-100 text-red-700 dark:bg-red-950 dark:text-red-300",
  MERGED: "bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300",
};

export default function AdminVenueList() {
  const { authRequest } = useAuth();
  const [query, setQuery] = useState<Query>({ q: "", status: "", page: 0, reload: 0 });
  const [result, setResult] = useState<Result | null>(null);
  const key = JSON.stringify(query);

  useEffect(() => {
    let cancelled = false;
    const params = new URLSearchParams({ page: String(query.page), size: String(PAGE_SIZE) });
    if (query.q) params.set("q", query.q);
    if (query.status) params.set("status", query.status);
    authRequest<AdminVenuePage>(`/admin/venues?${params}`)
      .then((data) => !cancelled && setResult({ key, data }))
      .catch((e: unknown) => !cancelled && setResult({ key, error: e instanceof ApiError ? e.message : "Không tải được danh sách" }));
    return () => {
      cancelled = true;
    };
  }, [authRequest, key, query]);

  const loading = result?.key !== key;
  const page = result?.data;
  const totalPages = page ? Math.max(1, Math.ceil(page.total / page.size)) : 1;

  return (
    <div className="flex flex-col gap-6">
      <form
        className="flex flex-wrap items-end gap-3"
        onSubmit={(e) => {
          e.preventDefault();
          const f = new FormData(e.currentTarget);
          setQuery((q) => ({ ...q, q: String(f.get("q") ?? "").trim(), status: String(f.get("status") ?? ""), page: 0 }));
        }}
      >
        <input name="q" type="search" placeholder="Tên quán hoặc slug…" aria-label="Tìm quán" className="min-w-60 flex-1 rounded-lg border border-zinc-300 bg-transparent px-3 py-2 text-sm dark:border-zinc-700" />
        <select name="status" aria-label="Trạng thái" className="rounded-lg border border-zinc-300 bg-transparent px-3 py-2 text-sm dark:border-zinc-700">
          <option value="">Mọi trạng thái</option>
          {(Object.keys(STATUS_LABEL) as VenueStatus[]).map((s) => (
            <option key={s} value={s}>
              {STATUS_LABEL[s]}
            </option>
          ))}
        </select>
        <button type="submit" className="rounded-lg border border-zinc-300 px-4 py-2 text-sm font-medium dark:border-zinc-700">
          Lọc
        </button>
        <JobTrigger
          path="/admin/venues/scan-duplicates"
          label="Quét quán trùng"
          done="Đã đưa vào hàng đợi."
          className="ml-auto"
        />
        <Link href="/admin/venues/new" className="rounded-lg bg-zinc-900 px-4 py-2 text-sm font-semibold text-white dark:bg-zinc-100 dark:text-zinc-900">
          + Thêm quán
        </Link>
      </form>

      {result?.error && <p role="alert" className="text-sm text-red-600">{result.error}</p>}

      <div className={`overflow-x-auto rounded-xl border border-zinc-200 dark:border-zinc-800 ${loading ? "opacity-60" : ""}`}>
        <table className="w-full text-sm">
          <thead className="bg-zinc-50 text-left text-zinc-500 dark:bg-zinc-900">
            <tr>
              <th className="px-3 py-2 font-medium">Quán</th>
              <th className="px-3 py-2 font-medium">Phường</th>
              <th className="px-3 py-2 font-medium">Trạng thái</th>
              <th className="px-3 py-2 font-medium">Vị trí</th>
              <th className="px-3 py-2 font-medium">Chủ quán</th>
            </tr>
          </thead>
          <tbody>
            {page?.items.map((v) => (
              <tr key={v.id} className="border-t border-zinc-100 dark:border-zinc-800">
                <td className="px-3 py-2">
                  <Link href={`/admin/venues/${v.id}`} className="font-medium hover:underline">
                    {v.name}
                  </Link>
                  <div className="text-xs text-zinc-500">
                    {v.slug}
                    {v.chain && ` · ${v.chain}`}
                  </div>
                </td>
                <td className="px-3 py-2 text-zinc-600 dark:text-zinc-400">{v.ward ?? "—"}</td>
                <td className="px-3 py-2">
                  <span className={`rounded-full px-2 py-0.5 text-xs font-medium ${STATUS_STYLE[v.status]}`}>{STATUS_LABEL[v.status]}</span>
                </td>
                <td className="px-3 py-2">{v.hasLocation ? "Đã ghim" : <span className="font-medium text-amber-700">Thiếu tọa độ</span>}</td>
                <td className="px-3 py-2 text-zinc-600 dark:text-zinc-400">{v.ownerEmail ?? "—"}</td>
              </tr>
            ))}
            {page && page.items.length === 0 && (
              <tr>
                <td colSpan={5} className="px-3 py-6 text-center text-zinc-500">
                  Không có quán nào.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      {page && (
        <nav className="flex items-center justify-between text-sm" aria-label="Phân trang">
          <span className="text-zinc-500">{page.total} quán</span>
          {totalPages > 1 && (
            <div className="flex items-center gap-3">
              <button type="button" disabled={query.page === 0} onClick={() => setQuery((q) => ({ ...q, page: q.page - 1 }))} className="rounded-lg border border-zinc-300 px-3 py-1 disabled:opacity-40 dark:border-zinc-700">
                Trước
              </button>
              <span>
                {query.page + 1}/{totalPages}
              </span>
              <button type="button" disabled={query.page + 1 >= totalPages} onClick={() => setQuery((q) => ({ ...q, page: q.page + 1 }))} className="rounded-lg border border-zinc-300 px-3 py-1 disabled:opacity-40 dark:border-zinc-700">
                Sau
              </button>
            </div>
          )}
        </nav>
      )}

      <VenueImport onImported={() => setQuery((q) => ({ ...q, reload: q.reload + 1 }))} />
    </div>
  );
}
