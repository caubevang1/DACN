"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { formatDateTime, JOB_STATUS_LABEL, type VenuePageRow } from "@/lib/types/pipeline";

/** Fanpages collected twice a day by the worker: last run, posts collected, "collect now". */
export default function VenuePageList() {
  const { authRequest } = useAuth();
  const [rows, setRows] = useState<VenuePageRow[] | null>(null);
  const [filter, setFilter] = useState("");
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null);
  const [busy, setBusy] = useState<number | null>(null);

  const running = rows?.some((r) => r.lastJobStatus === "PENDING" || r.lastJobStatus === "RUNNING") ?? false;

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<VenuePageRow[]>("/admin/venue-pages")
        .then((r) => !cancelled && setRows(r))
        .catch(() => {});
    void load();
    // follow a run in progress (an Apify run takes up to a few minutes)
    const timer = running ? setInterval(load, 5000) : undefined;
    return () => {
      cancelled = true;
      if (timer) clearInterval(timer);
    };
  }, [authRequest, reload, running]);

  async function crawl(row: VenuePageRow) {
    setBusy(row.id);
    setMessage(null);
    try {
      await authRequest(`/admin/venue-pages/${row.id}/crawl`, { method: "POST" });
      setMessage({ ok: true, text: `Đã xếp lịch thu thập fanpage của ${row.venueName}.` });
      setReload((r) => r + 1);
    } catch (e) {
      setMessage({ ok: false, text: e instanceof ApiError ? e.message : "Không xếp lịch được" });
    } finally {
      setBusy(null);
    }
  }

  const needle = filter.trim().toLowerCase();
  const shown = (rows ?? []).filter(
    (r) => !needle || r.venueName.toLowerCase().includes(needle) || r.pageUrl.toLowerCase().includes(needle),
  );

  return (
    <div className="flex flex-col gap-4">
      <p className="text-sm text-zinc-600 dark:text-zinc-400">
        Worker tự lấy bài mới trên fanpage của các quán đang hiển thị lúc 07:30 và 19:30 (cần APIFY_TOKEN), chỉ đọc bài
        của trang, không đọc bình luận. Bài có giá hoặc ưu đãi thành đề xuất ở trang Đề xuất. Sửa đường dẫn fanpage trong
        trang sửa quán.
      </p>
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <input
          type="search"
          value={filter}
          onChange={(e) => setFilter(e.target.value)}
          placeholder="Lọc theo tên quán hoặc đường dẫn…"
          aria-label="Lọc fanpage"
          className="w-72 rounded-lg border border-zinc-300 bg-transparent px-3 py-1.5 dark:border-zinc-700"
        />
        <span className="text-zinc-500">{rows ? `${shown.length}/${rows.length} trang` : "Đang tải…"}</span>
        <button type="button" onClick={() => setReload((r) => r + 1)} className="ml-auto underline">
          Tải lại
        </button>
      </div>
      {message && (
        <p role={message.ok ? "status" : "alert"} className={`text-sm ${message.ok ? "text-green-700 dark:text-green-400" : "text-red-600"}`}>
          {message.text}
        </p>
      )}
      <div className="overflow-x-auto rounded-xl border border-zinc-200 dark:border-zinc-800">
        <table className="w-full text-sm">
          <thead className="bg-zinc-50 text-left text-zinc-500 dark:bg-zinc-900">
            <tr>
              <th className="px-3 py-2 font-medium">Quán · fanpage</th>
              <th className="px-3 py-2 font-medium">Bài mới nhất</th>
              <th className="px-3 py-2 font-medium">Bài 30 ngày</th>
              <th className="px-3 py-2 font-medium">Lần thu thập cuối</th>
              <th className="px-3 py-2" />
            </tr>
          </thead>
          <tbody>
            {shown.map((r) => {
              const active = r.venueStatus === "ACTIVE";
              const inFlight = r.lastJobStatus === "PENDING" || r.lastJobStatus === "RUNNING";
              return (
                <tr key={r.id} className="border-t border-zinc-100 align-top dark:border-zinc-800">
                  <td className="px-3 py-2">
                    <Link href={`/venues/${r.venueSlug}`} className="font-medium hover:underline">
                      {r.venueName}
                    </Link>
                    {!active && <span className="ml-2 text-xs text-zinc-500">(không hiển thị)</span>}
                    {r.connected && <span className="ml-2 text-xs text-zinc-500">(đã kết nối Graph API)</span>}
                    <div className="max-w-xs truncate text-xs">
                      <a href={r.pageUrl} target="_blank" rel="noopener noreferrer nofollow" className="text-zinc-500 underline">
                        {r.pageUrl}
                      </a>
                    </div>
                  </td>
                  <td className="px-3 py-2 whitespace-nowrap">{r.lastPostAt ? formatDateTime(r.lastPostAt) : r.lastJobStatus ? "Chưa có bài" : "Chưa thu thập"}</td>
                  <td className="px-3 py-2">{r.posts30d}</td>
                  <td className="max-w-sm px-3 py-2">
                    {r.lastJobStatus ? (
                      <>
                        <span className={r.lastJobStatus === "FAILED" ? "font-medium text-red-600" : ""}>
                          {JOB_STATUS_LABEL[r.lastJobStatus]}
                        </span>
                        <span className="text-xs text-zinc-500"> · {formatDateTime(r.lastJobAt)}</span>
                        {r.lastJobError && (
                          <div className="text-xs break-words text-zinc-600 dark:text-zinc-400">{r.lastJobError}</div>
                        )}
                      </>
                    ) : (
                      "—"
                    )}
                  </td>
                  <td className="px-3 py-2 text-right">
                    {active && (
                      <button
                        type="button"
                        disabled={busy === r.id || inFlight}
                        onClick={() => crawl(r)}
                        className="rounded-lg border border-zinc-300 px-3 py-1 font-medium whitespace-nowrap hover:bg-zinc-100 disabled:opacity-50 dark:border-zinc-700 dark:hover:bg-zinc-800"
                      >
                        {inFlight ? "Đang thu thập…" : "Thu thập ngay"}
                      </button>
                    )}
                  </td>
                </tr>
              );
            })}
            {rows && shown.length === 0 && (
              <tr>
                <td colSpan={5} className="px-3 py-6 text-center text-zinc-500">
                  Không có fanpage nào.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
