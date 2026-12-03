"use client";

import { useEffect, useState } from "react";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { formatDateTime, formatTime, JOB_STATUS_LABEL, JOB_TYPE_LABEL, type JobPage, type JobStatus } from "@/lib/types/pipeline";

const TABS: { value: JobStatus | "OPEN"; label: string; count: (c: JobPage["counts"]) => number | null }[] = [
  { value: "FAILED", label: "Lỗi", count: (c) => c.failed },
  { value: "OPEN", label: "Đang chờ, đang chạy", count: (c) => c.pending + c.running },
  { value: "DONE", label: "Xong", count: () => null },
];

/** Background jobs: last error and retry for jobs out of attempts. */
export default function JobList() {
  const { authRequest } = useAuth();
  const [tab, setTab] = useState<JobStatus | "OPEN">("FAILED");
  const [data, setData] = useState<JobPage | null>(null);
  const [reload, setReload] = useState(0);
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState<number | null>(null);

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<JobPage>(`/admin/jobs?status=${tab}&limit=100`)
        .then((p) => !cancelled && setData(p))
        .catch(() => {});
    void load();
    const timer = tab === "OPEN" ? setInterval(load, 3000) : undefined;
    return () => {
      cancelled = true;
      if (timer) clearInterval(timer);
    };
  }, [authRequest, tab, reload]);

  async function retry(id: number) {
    setBusy(id);
    setMessage(null);
    try {
      await authRequest(`/admin/jobs/${id}/retry`, { method: "POST" });
      setReload((r) => r + 1);
    } catch (e) {
      setMessage(e instanceof ApiError ? e.message : "Không chạy lại được");
    } finally {
      setBusy(null);
    }
  }

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        {TABS.map((t) => {
          const n = data ? t.count(data.counts) : null;
          return (
            <button
              key={t.value}
              type="button"
              aria-pressed={tab === t.value}
              onClick={() => setTab(t.value)}
              className={`rounded-full px-3 py-1 ${tab === t.value ? "bg-zinc-900 text-white dark:bg-zinc-100 dark:text-zinc-900" : "border border-zinc-300 dark:border-zinc-700"}`}
            >
              {t.label}
              {n != null && ` (${n})`}
            </button>
          );
        })}
        <button type="button" onClick={() => setReload((r) => r + 1)} className="ml-auto underline">
          Tải lại
        </button>
      </div>
      {message && (
        <p role="alert" className="text-sm text-red-600">
          {message}
        </p>
      )}
      <div className="overflow-x-auto rounded-xl border border-zinc-200 dark:border-zinc-800">
        <table className="w-full text-sm">
          <thead className="bg-zinc-50 text-left text-zinc-500 dark:bg-zinc-900">
            <tr>
              <th className="px-3 py-2 font-medium">Tác vụ</th>
              <th className="px-3 py-2 font-medium">Quán</th>
              <th className="px-3 py-2 font-medium">Trạng thái</th>
              <th className="px-3 py-2 font-medium">Lỗi cuối</th>
              <th className="px-3 py-2" />
            </tr>
          </thead>
          <tbody>
            {data?.items.map((j) => (
              <tr key={j.id} className="border-t border-zinc-100 align-top dark:border-zinc-800">
                <td className="px-3 py-2">
                  <div className="font-medium">
                    #{j.id} {JOB_TYPE_LABEL[j.type] ?? j.type}
                  </div>
                  <div className="text-xs text-zinc-500">Tạo {formatDateTime(j.createdAt)}</div>
                </td>
                <td className="px-3 py-2">{j.venueName ?? "—"}</td>
                <td className="px-3 py-2">
                  <span className={j.status === "FAILED" ? "font-medium text-red-600" : ""}>{JOB_STATUS_LABEL[j.status]}</span>
                  <div className="text-xs text-zinc-500">
                    {j.attempts} lần chạy
                    {j.status === "PENDING" && j.attempts > 0 && ` · thử lại lúc ${formatTime(j.runAt)}`}
                  </div>
                </td>
                <td className="max-w-md px-3 py-2 text-xs break-words text-zinc-600 dark:text-zinc-400">{j.lastError ?? "—"}</td>
                <td className="px-3 py-2 text-right">
                  {j.status === "FAILED" && (
                    <button
                      type="button"
                      disabled={busy === j.id}
                      onClick={() => retry(j.id)}
                      className="rounded-lg border border-zinc-300 px-3 py-1 font-medium hover:bg-zinc-100 disabled:opacity-50 dark:border-zinc-700 dark:hover:bg-zinc-800"
                    >
                      Chạy lại
                    </button>
                  )}
                </td>
              </tr>
            ))}
            {data && data.items.length === 0 && (
              <tr>
                <td colSpan={5} className="px-3 py-6 text-center text-zinc-500">
                  Không có tác vụ nào.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
