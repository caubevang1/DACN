"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import {
  formatDateTime,
  PROPOSAL_TYPE_LABEL,
  type ProposalPage,
  type ProposalStatus,
  type ProposalType,
} from "@/lib/types/pipeline";

const STATUS_TABS: { value: ProposalStatus | "ALL"; label: string }[] = [
  { value: "PENDING", label: "Chờ duyệt" },
  { value: "APPROVED", label: "Đã duyệt" },
  { value: "REJECTED", label: "Đã từ chối" },
  { value: "ALL", label: "Tất cả" },
];

const TYPES = Object.keys(PROPOSAL_TYPE_LABEL) as ProposalType[];

/** Hàng đợi đề xuất: độ tin cậy cao lên đầu, lọc theo loại và trạng thái. */
export default function ProposalQueue() {
  const { authRequest } = useAuth();
  const [status, setStatus] = useState<ProposalStatus | "ALL">("PENDING");
  const [type, setType] = useState<ProposalType | "">("");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<{ key: string; page?: ProposalPage; error?: string } | null>(null);
  const key = `${status}|${type}|${page}`;

  useEffect(() => {
    let cancelled = false;
    const qs = new URLSearchParams({ status, page: String(page), size: "30" });
    if (type) qs.set("type", type);
    authRequest<ProposalPage>(`/admin/proposals?${qs}`)
      .then((p) => !cancelled && setData({ key, page: p }))
      .catch((e: unknown) => !cancelled && setData({ key, error: e instanceof ApiError ? e.message : "Không tải được" }));
    return () => {
      cancelled = true;
    };
  }, [authRequest, key, page, status, type]);

  const current = data?.key === key ? data : null;
  const pending = current?.page?.pending ?? data?.page?.pending ?? {};
  const totalPages = current?.page ? Math.ceil(current.page.total / current.page.size) : 0;

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        {STATUS_TABS.map((t) => (
          <button
            key={t.value}
            type="button"
            onClick={() => {
              setStatus(t.value);
              setPage(0);
            }}
            aria-pressed={status === t.value}
            className={`rounded-full px-3 py-1 ${status === t.value ? "bg-zinc-900 text-white dark:bg-zinc-100 dark:text-zinc-900" : "border border-zinc-300 dark:border-zinc-700"}`}
          >
            {t.label}
          </button>
        ))}
        <select
          value={type}
          onChange={(e) => {
            setType(e.target.value as ProposalType | "");
            setPage(0);
          }}
          aria-label="Loại đề xuất"
          className="ml-auto rounded-lg border border-zinc-300 bg-transparent px-3 py-1.5 dark:border-zinc-700"
        >
          <option value="">Mọi loại</option>
          {TYPES.map((t) => (
            <option key={t} value={t}>
              {PROPOSAL_TYPE_LABEL[t]}
              {pending[t] ? ` (${pending[t]} chờ)` : ""}
            </option>
          ))}
        </select>
      </div>

      {current?.error && (
        <p role="alert" className="text-sm text-red-600">
          {current.error}
        </p>
      )}

      <div className="overflow-x-auto rounded-xl border border-zinc-200 dark:border-zinc-800">
        <table className="w-full text-sm">
          <thead className="bg-zinc-50 text-left text-zinc-500 dark:bg-zinc-900">
            <tr>
              <th className="px-3 py-2 font-medium">Độ tin cậy</th>
              <th className="px-3 py-2 font-medium">Loại</th>
              <th className="px-3 py-2 font-medium">Quán</th>
              <th className="px-3 py-2 font-medium">Tóm tắt</th>
              <th className="px-3 py-2 font-medium">Tạo lúc</th>
            </tr>
          </thead>
          <tbody className={current ? "" : "opacity-50"}>
            {(current?.page ?? data?.page)?.items.map((p) => (
              <tr key={p.id} className="border-t border-zinc-100 dark:border-zinc-800">
                <td className="px-3 py-2">
                  <Confidence value={p.confidence} />
                </td>
                <td className="px-3 py-2">
                  <Link href={`/admin/proposals/${p.id}`} className="font-medium underline">
                    {PROPOSAL_TYPE_LABEL[p.type]} #{p.id}
                  </Link>
                  {p.status !== "PENDING" && <div className="text-xs text-zinc-500">{p.status === "APPROVED" ? "Đã duyệt" : p.status === "REJECTED" ? "Đã từ chối" : "Chờ chủ quán"}</div>}
                </td>
                <td className="px-3 py-2">{p.venueName}</td>
                <td className="px-3 py-2">
                  <span className="line-clamp-2 max-w-md">{p.summary ?? "—"}</span>
                  {p.warnings > 0 && <span className="text-xs text-amber-600">{p.warnings} cảnh báo</span>}
                </td>
                <td className="whitespace-nowrap px-3 py-2 text-zinc-500">{formatDateTime(p.createdAt)}</td>
              </tr>
            ))}
            {current?.page && current.page.items.length === 0 && (
              <tr>
                <td colSpan={5} className="px-3 py-6 text-center text-zinc-500">
                  Không có đề xuất nào.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      {totalPages > 1 && (
        <div className="flex items-center justify-center gap-3 text-sm">
          <button type="button" disabled={page === 0} onClick={() => setPage(page - 1)} className="underline disabled:opacity-40">
            Trước
          </button>
          <span>
            Trang {page + 1}/{totalPages}
          </span>
          <button type="button" disabled={page + 1 >= totalPages} onClick={() => setPage(page + 1)} className="underline disabled:opacity-40">
            Sau
          </button>
        </div>
      )}
    </div>
  );
}

export function Confidence({ value }: { value: number | null }) {
  if (value == null) return <span className="text-zinc-400">—</span>;
  const pct = Math.round(value * 100);
  const tone = pct >= 80 ? "bg-emerald-500" : pct >= 50 ? "bg-amber-500" : "bg-red-500";
  return (
    <span className="flex items-center gap-2" title={`Độ tin cậy ${pct}%`}>
      <span className="h-1.5 w-12 overflow-hidden rounded-full bg-zinc-200 dark:bg-zinc-800">
        <span className={`block h-full ${tone}`} style={{ width: `${pct}%` }} />
      </span>
      <span className="tabular-nums">{pct}%</span>
    </span>
  );
}
