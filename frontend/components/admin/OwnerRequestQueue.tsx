"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { FormMessage } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { REMOVAL_SCOPE_LABEL, REQUEST_STATUS_LABEL, type RequestPage, type RequestRow } from "@/lib/types/owner";
import { formatDateTime } from "@/lib/types/pipeline";

const FILTERS = {
  claim: ["PENDING", "APPROVED", "REJECTED", "ALL"],
  removal: ["PENDING", "DONE", "REJECTED", "ALL"],
} as const;
const base = { claim: "/admin/claims", removal: "/admin/removals" };

/** Admin queue of claims ({@code kind="claim"}) or removal requests ({@code "removal"}). */
export default function OwnerRequestQueue({ kind }: { kind: "claim" | "removal" }) {
  const { authRequest } = useAuth();
  const [status, setStatus] = useState<string>("PENDING");
  const [page, setPage] = useState<RequestPage | null>(null);
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState<{ tone: "error" | "success"; text: string } | null>(null);

  useEffect(() => {
    let cancelled = false;
    authRequest<RequestPage>(`${base[kind]}?status=${status}`)
      .then((p) => !cancelled && setPage(p))
      .catch(() => !cancelled && setPage({ items: [], pending: 0 }));
    return () => {
      cancelled = true;
    };
  }, [authRequest, kind, status, reload]);

  async function act(path: string, body: unknown, done: string) {
    setMessage(null);
    try {
      await authRequest(path, { method: "POST", body });
      setMessage({ tone: "success", text: done });
      setReload((r) => r + 1);
    } catch (err) {
      setMessage({ tone: "error", text: err instanceof ApiError ? err.message : "Thao tác thất bại" });
    }
  }

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        {FILTERS[kind].map((s) => (
          <button
            key={s}
            type="button"
            onClick={() => setStatus(s)}
            className={`rounded-full px-3 py-1 ${status === s ? "bg-zinc-900 text-white dark:bg-zinc-100 dark:text-zinc-900" : "border border-zinc-300 dark:border-zinc-700"}`}
          >
            {s === "ALL" ? "Tất cả" : REQUEST_STATUS_LABEL[s]}
            {s === "PENDING" && page && page.pending > 0 && ` (${page.pending})`}
          </button>
        ))}
      </div>
      {message && <FormMessage tone={message.tone}>{message.text}</FormMessage>}
      {page === null ? (
        <p className="text-sm text-zinc-500">Đang tải…</p>
      ) : page.items.length === 0 ? (
        <p className="text-sm text-zinc-500">Không có yêu cầu nào.</p>
      ) : (
        <ul className="flex flex-col gap-3">
          {page.items.map((r) => (
            <RequestItem key={r.id} kind={kind} row={r} onAct={act} />
          ))}
        </ul>
      )}
    </div>
  );
}

function RequestItem({
  kind,
  row,
  onAct,
}: {
  kind: "claim" | "removal";
  row: RequestRow;
  onAct: (path: string, body: unknown, done: string) => Promise<void>;
}) {
  const { authBlob } = useAuth();
  const [note, setNote] = useState("");
  const [pending, setPending] = useState(false);
  const [evidenceError, setEvidenceError] = useState(false);
  const path = `${base[kind]}/${row.id}`;

  async function openEvidence() {
    // open the tab synchronously so popup blockers allow it, then point it at the blob
    const tab = window.open("", "_blank");
    try {
      const blob = await authBlob(`${path}/evidence`);
      const url = URL.createObjectURL(blob);
      if (tab) tab.location.href = url;
      setTimeout(() => URL.revokeObjectURL(url), 60_000);
    } catch {
      tab?.close();
      setEvidenceError(true);
    }
  }

  async function run(p: string, body: unknown, done: string) {
    setPending(true);
    await onAct(p, body, done);
    setPending(false);
  }

  return (
    <li className="flex flex-col gap-3 rounded-xl border border-zinc-200 p-4 text-sm dark:border-zinc-800">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <Link href={`/venues/${row.venueSlug}`} target="_blank" className="font-semibold hover:underline">
            {row.venueName}
          </Link>
          {row.scope && <span className="ml-2 rounded bg-zinc-100 px-1.5 py-0.5 text-xs dark:bg-zinc-800">{REMOVAL_SCOPE_LABEL[row.scope]}</span>}
          <p className="text-zinc-500">
            {row.userName} · {row.userEmail}
            {row.userPhone && ` · ${row.userPhone}`}
            {row.requesterIsOwner && <span className="ml-1 text-emerald-700">(chủ quán)</span>}
          </p>
          {kind === "claim" && row.currentOwnerEmail && <p className="text-amber-700">Quán đang có chủ: {row.currentOwnerEmail}</p>}
          {row.venueStatus !== "ACTIVE" && <p className="text-zinc-500">Trạng thái quán: {row.venueStatus}</p>}
        </div>
        <div className="text-right text-xs text-zinc-500">
          <p>{formatDateTime(row.createdAt)}</p>
          <p>{REQUEST_STATUS_LABEL[row.status]}</p>
        </div>
      </div>
      {row.message && <blockquote className="rounded-lg border-l-4 border-zinc-300 bg-zinc-50 p-3 whitespace-pre-wrap dark:border-zinc-700 dark:bg-zinc-900">{row.message}</blockquote>}
      <div className="flex flex-wrap items-center gap-3">
        {row.hasEvidence ? (
          <button type="button" onClick={openEvidence} className="underline">
            Xem bằng chứng
          </button>
        ) : (
          <span className="text-zinc-500">Không kèm bằng chứng</span>
        )}
        {evidenceError && <span className="text-red-600">Không mở được tệp</span>}
      </div>
      {row.status === "PENDING" ? (
        <div className="flex flex-wrap items-center gap-2">
          <input
            value={note}
            onChange={(e) => setNote(e.target.value)}
            maxLength={1000}
            placeholder={kind === "claim" ? "Lý do từ chối" : "Ghi chú (bắt buộc khi từ chối)"}
            className="min-w-64 flex-1 rounded-lg border border-zinc-300 bg-transparent px-3 py-1.5 dark:border-zinc-700"
            disabled={pending}
          />
          {kind === "claim" ? (
            <>
              <button type="button" disabled={pending} onClick={() => run(`${path}/approve`, undefined, `Đã giao ${row.venueName} cho ${row.userEmail}.`)} className="rounded-lg bg-zinc-900 px-3 py-1.5 font-semibold text-white disabled:opacity-60 dark:bg-zinc-100 dark:text-zinc-900">
                Duyệt
              </button>
              <button type="button" disabled={pending || note.trim() === ""} onClick={() => run(`${path}/reject`, { note }, "Đã từ chối yêu cầu.")} className="rounded-lg border border-zinc-300 px-3 py-1.5 disabled:opacity-50 dark:border-zinc-700">
                Từ chối
              </button>
            </>
          ) : (
            <>
              <button
                type="button"
                disabled={pending}
                onClick={() => {
                  if (row.scope === "VENUE" && !window.confirm(`Ẩn quán ${row.venueName} khỏi trang công khai?`)) return;
                  void run(`${path}/resolve`, { action: "DONE", note: note || null }, "Đã xử lý yêu cầu.");
                }}
                className="rounded-lg bg-zinc-900 px-3 py-1.5 font-semibold text-white disabled:opacity-60 dark:bg-zinc-100 dark:text-zinc-900"
              >
                {row.scope === "VENUE" ? "Ẩn quán" : row.scope === "PRICE_LIST" ? "Gỡ bảng giá" : row.scope === "EVENTS" ? "Gỡ sự kiện" : "Đánh dấu đã xử lý"}
              </button>
              <button type="button" disabled={pending || note.trim() === ""} onClick={() => run(`${path}/resolve`, { action: "REJECTED", note }, "Đã từ chối yêu cầu.")} className="rounded-lg border border-zinc-300 px-3 py-1.5 disabled:opacity-50 dark:border-zinc-700">
                Từ chối
              </button>
            </>
          )}
        </div>
      ) : (
        row.reviewNote && (
          <p className="text-zinc-500">
            Ghi chú: {row.reviewNote}
            {row.reviewerEmail && ` · ${row.reviewerEmail}`}
          </p>
        )
      )}
    </li>
  );
}
