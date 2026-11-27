"use client";

import { useState } from "react";
import { FormMessage } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { ImportReport } from "@/lib/types/admin";

/** Nhập quán từ CSV: xem trước (chạy thử) rồi mới ghi. */
export default function VenueImport({ onImported }: { onImported: () => void }) {
  const { authRequest } = useAuth();
  const [file, setFile] = useState<File | null>(null);
  const [report, setReport] = useState<ImportReport | null>(null);
  const [pending, setPending] = useState(false);
  const [message, setMessage] = useState<{ tone: "error" | "success"; text: string } | null>(null);

  async function send(dryRun: boolean) {
    if (!file) return;
    const body = new FormData();
    body.append("file", file);
    setPending(true);
    setMessage(null);
    try {
      const result = await authRequest<ImportReport>(`/admin/venues/import?dryRun=${dryRun}`, { method: "POST", body });
      setReport(result);
      if (!dryRun) {
        setMessage({ tone: "success", text: `Đã thêm ${result.created.length} quán.` });
        setFile(null);
        onImported();
      }
    } catch (err) {
      if (err instanceof ApiError && isReport(err.body)) {
        setReport(err.body);
        setMessage({ tone: "error", text: "Tệp còn lỗi nên chưa ghi dòng nào." });
      } else {
        setReport(null);
        setMessage({ tone: "error", text: err instanceof ApiError ? err.message : "Không gửi được tệp" });
      }
    } finally {
      setPending(false);
    }
  }

  const canImport = report?.dryRun && report.errors.length === 0 && report.created.length > 0;

  return (
    <section className="flex flex-col gap-3 rounded-xl border border-zinc-200 p-5 dark:border-zinc-800" aria-labelledby="import-heading">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 id="import-heading" className="text-lg font-semibold">
          Nhập từ CSV
        </h2>
        <a href="/venues-template.csv" download className="text-sm underline">
          Tải tệp mẫu
        </a>
      </div>
      <p className="text-sm text-zinc-600 dark:text-zinc-400">
        Cột: <code>name,address,ward,lat,lng,phone,chain,fanpage</code> (chỉ <code>name</code> bắt buộc), mã UTF-8.
        Quán trùng tên và địa chỉ với quán đã có sẽ được bỏ qua.
      </p>
      <div className="flex flex-wrap items-center gap-3">
        <input
          type="file"
          accept=".csv,text/csv"
          aria-label="Chọn tệp CSV"
          onChange={(e) => {
            setFile(e.target.files?.[0] ?? null);
            setReport(null);
            setMessage(null);
          }}
          className="text-sm"
        />
        <button
          type="button"
          disabled={!file || pending}
          onClick={() => send(true)}
          className="rounded-lg border border-zinc-300 px-3 py-1.5 text-sm font-medium disabled:opacity-50 dark:border-zinc-700"
        >
          Xem trước
        </button>
        <button
          type="button"
          disabled={!canImport || pending}
          onClick={() => send(false)}
          className="rounded-lg bg-zinc-900 px-3 py-1.5 text-sm font-semibold text-white disabled:opacity-40 dark:bg-zinc-100 dark:text-zinc-900"
        >
          {pending ? "Đang xử lý…" : `Nhập ${report?.dryRun ? report.created.length : ""} quán`}
        </button>
      </div>

      {message && <FormMessage tone={message.tone}>{message.text}</FormMessage>}

      {report && (
        <div className="flex flex-col gap-3 text-sm">
          <p>
            {report.dryRun ? "Xem trước" : "Kết quả"}: {report.total} dòng · <strong>{report.created.length}</strong> sẽ thêm ·{" "}
            {report.skipped.length} bỏ qua · <span className={report.errors.length ? "font-semibold text-red-600" : ""}>{report.errors.length} lỗi</span>
          </p>
          {report.errors.length > 0 && (
            <ReportTable title="Lỗi (sửa tệp rồi xem trước lại)" rows={report.errors.map((e) => [e.line, e.message])} tone="error" />
          )}
          {report.skipped.length > 0 && (
            <ReportTable title="Bỏ qua" rows={report.skipped.map((s) => [s.line, `${s.name} – ${s.reason}`])} />
          )}
          {report.created.length > 0 && (
            <ReportTable
              title={report.dryRun ? "Sẽ thêm" : "Đã thêm"}
              rows={report.created.map((c) => [
                c.line,
                `${c.name} → /venues/${c.slug}${c.chain ? ` · chuỗi ${c.chain}${c.newChain ? " (mới)" : ""}` : ""}`,
              ])}
            />
          )}
        </div>
      )}
    </section>
  );
}

function ReportTable({ title, rows, tone }: { title: string; rows: [number, string][]; tone?: "error" }) {
  return (
    <details open={tone === "error"} className="rounded-lg border border-zinc-200 dark:border-zinc-800">
      <summary className={`cursor-pointer px-3 py-2 font-medium ${tone === "error" ? "text-red-600" : ""}`}>
        {title} ({rows.length})
      </summary>
      <table className="w-full">
        <tbody>
          {rows.map(([line, text]) => (
            <tr key={`${line}-${text}`} className="border-t border-zinc-100 dark:border-zinc-800">
              <td className="w-20 px-3 py-1.5 text-zinc-500">Dòng {line}</td>
              <td className="px-3 py-1.5">{text}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </details>
  );
}

function isReport(v: unknown): v is ImportReport {
  return typeof v === "object" && v !== null && Array.isArray((v as ImportReport).errors) && "dryRun" in v;
}
