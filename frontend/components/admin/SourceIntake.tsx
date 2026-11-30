"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { FormMessage, SubmitButton } from "@/components/auth/FormField";
import VenuePicker from "@/components/admin/VenuePicker";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { AdminVenueRow } from "@/lib/types/admin";
import { formatDate, formatDateTime, JOB_STATUS_LABEL, SOURCE_RESULT_LABEL, type SourceRow } from "@/lib/types/pipeline";

type Mode = "IMAGE" | "POST";

const inputClass = "rounded-lg border border-zinc-300 bg-transparent px-3 py-2 text-sm dark:border-zinc-700";

/** Đưa nguồn vào pipeline và theo dõi tiến độ xử lý. */
export default function SourceIntake() {
  const { authRequest } = useAuth();
  const [venue, setVenue] = useState<AdminVenueRow | null>(null);
  const [mode, setMode] = useState<Mode>("IMAGE");
  const [pending, setPending] = useState(false);
  const [message, setMessage] = useState<{ tone: "error" | "success"; text: string } | null>(null);
  const [sources, setSources] = useState<SourceRow[] | null>(null);
  const [reload, setReload] = useState(0);
  const [formKey, setFormKey] = useState(0);

  const working = sources?.some((s) => s.jobStatus === "PENDING" || s.jobStatus === "RUNNING") ?? false;

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<{ items: SourceRow[] }>("/admin/sources?limit=30")
        .then((page) => !cancelled && setSources(page.items))
        .catch(() => {});
    void load();
    // còn việc đang chạy thì tự cập nhật để thấy đề xuất xuất hiện sau vài giây
    const timer = working ? setInterval(load, 3000) : undefined;
    return () => {
      cancelled = true;
      if (timer) clearInterval(timer);
    };
  }, [authRequest, reload, working]);

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!venue) {
      setMessage({ tone: "error", text: "Chọn quán trước" });
      return;
    }
    const form = new FormData(e.currentTarget);
    form.set("venueId", String(venue.id));
    for (const key of ["url", "postedOn", "text"]) {
      if (String(form.get(key) ?? "").trim() === "") form.delete(key);
    }
    const file = form.get("file");
    if (file instanceof File && file.size === 0) form.delete("file");
    if (mode === "IMAGE" && !form.has("file")) {
      setMessage({ tone: "error", text: "Chọn ảnh bảng giá" });
      return;
    }
    setPending(true);
    setMessage(null);
    try {
      await authRequest(mode === "IMAGE" ? "/admin/sources/image" : "/admin/sources/post", {
        method: "POST",
        body: form,
      });
      setMessage({ tone: "success", text: "Đã đưa vào hàng đợi. Đề xuất sẽ xuất hiện sau vài giây." });
      setFormKey((k) => k + 1);
      setReload((r) => r + 1);
    } catch (err) {
      setMessage({ tone: "error", text: err instanceof ApiError ? err.message : "Gửi thất bại, vui lòng thử lại" });
    } finally {
      setPending(false);
    }
  }

  return (
    <div className="flex flex-col gap-8">
      <section className="grid gap-6 rounded-xl border border-zinc-200 p-5 lg:grid-cols-[1fr_1fr] dark:border-zinc-800">
        <div className="flex flex-col gap-4">
          <div className="flex flex-col gap-1.5 text-sm">
            <span className="font-medium">Quán</span>
            <VenuePicker value={venue} onChange={setVenue} disabled={pending} />
          </div>
          <div role="tablist" aria-label="Loại nguồn" className="flex gap-2 text-sm">
            {(
              [
                ["IMAGE", "Ảnh bảng giá"],
                ["POST", "Bài đăng"],
              ] as const
            ).map(([m, label]) => (
              <button
                key={m}
                type="button"
                role="tab"
                aria-selected={mode === m}
                onClick={() => setMode(m)}
                className={`rounded-full px-3 py-1 ${mode === m ? "bg-zinc-900 text-white dark:bg-zinc-100 dark:text-zinc-900" : "border border-zinc-300 dark:border-zinc-700"}`}
              >
                {label}
              </button>
            ))}
          </div>
          <p className="text-sm text-zinc-500">
            {mode === "IMAGE"
              ? "Ảnh JPG, PNG hoặc WebP tối đa 10 MB. Gemini đọc bảng giá, so với bảng hiện tại rồi tạo đề xuất chờ duyệt."
              : "Dán nội dung bài trên fanpage (có thể kèm ảnh). Gemini phân loại: đổi giá, sự kiện hay không liên quan."}
          </p>
        </div>

        <form key={formKey} onSubmit={handleSubmit} className="flex flex-col gap-3" noValidate>
          {message && <FormMessage tone={message.tone}>{message.text}</FormMessage>}
          {mode === "POST" && (
            <label className="flex flex-col gap-1.5 text-sm">
              <span className="font-medium">Nội dung bài đăng</span>
              <textarea name="text" rows={6} maxLength={20000} className={inputClass} disabled={pending} />
            </label>
          )}
          <label className="flex flex-col gap-1.5 text-sm">
            <span className="font-medium">{mode === "IMAGE" ? "Ảnh bảng giá" : "Ảnh kèm bài (không bắt buộc)"}</span>
            <input name="file" type="file" accept="image/jpeg,image/png,image/webp" disabled={pending} className="text-sm" />
          </label>
          <div className="grid grid-cols-2 gap-3">
            <label className="flex flex-col gap-1.5 text-sm">
              <span className="font-medium">Ngày đăng</span>
              <input name="postedOn" type="date" className={inputClass} disabled={pending} />
            </label>
            <label className="flex flex-col gap-1.5 text-sm">
              <span className="font-medium">Đường dẫn gốc</span>
              <input name="url" type="url" placeholder="https://facebook.com/…" className={inputClass} disabled={pending} />
            </label>
          </div>
          <p className="text-xs text-zinc-500">
            Ngày đăng dùng làm ngày xác nhận bảng giá. Bài trên fanpage chính thức của quán (đường dẫn khớp fanpage đã khai báo) được ưu tiên hơn dữ liệu chủ quán nếu mới hơn.
          </p>
          <div>
            <SubmitButton pending={pending}>Gửi xử lý</SubmitButton>
          </div>
        </form>
      </section>

      <section className="flex flex-col gap-3">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-semibold">Nguồn gần đây</h2>
          <button type="button" onClick={() => setReload((r) => r + 1)} className="text-sm underline">
            Tải lại
          </button>
        </div>
        <div className="overflow-x-auto rounded-xl border border-zinc-200 dark:border-zinc-800">
          <table className="w-full text-sm">
            <thead className="bg-zinc-50 text-left text-zinc-500 dark:bg-zinc-900">
              <tr>
                <th className="px-3 py-2 font-medium">Nguồn</th>
                <th className="px-3 py-2 font-medium">Quán</th>
                <th className="px-3 py-2 font-medium">Xử lý</th>
                <th className="px-3 py-2 font-medium">Kết quả</th>
              </tr>
            </thead>
            <tbody>
              {sources?.map((s) => (
                <tr key={s.id} className="border-t border-zinc-100 align-top dark:border-zinc-800">
                  <td className="px-3 py-2">
                    <div className="font-medium">
                      #{s.id} {s.kind === "IMAGE" ? "Ảnh bảng giá" : "Bài đăng"}
                    </div>
                    {s.preview && <div className="line-clamp-2 max-w-sm text-xs text-zinc-500">{s.preview}</div>}
                    <div className="text-xs text-zinc-500">
                      Gửi {formatDateTime(s.collectedAt)}
                      {s.postedAt && ` · đăng ${formatDate(s.postedAt)}`}
                    </div>
                  </td>
                  <td className="px-3 py-2">{s.venueName ?? "—"}</td>
                  <td className="px-3 py-2">
                    {s.jobStatus ? (
                      <span className={s.jobStatus === "FAILED" ? "font-medium text-red-600" : ""}>
                        {JOB_STATUS_LABEL[s.jobStatus]}
                        {s.jobStatus === "PENDING" && (s.jobAttempts ?? 0) > 0 && ` (thử lại lần ${s.jobAttempts})`}
                      </span>
                    ) : (
                      "—"
                    )}
                    {s.jobError && <div className="max-w-xs text-xs text-red-600">{s.jobError}</div>}
                  </td>
                  <td className="px-3 py-2">
                    {s.result ? SOURCE_RESULT_LABEL[s.result] : "—"}
                    {s.firstPendingProposalId && (
                      <Link href={`/admin/proposals/${s.firstPendingProposalId}`} className="ml-2 font-medium underline">
                        Duyệt ({s.pendingProposals})
                      </Link>
                    )}
                  </td>
                </tr>
              ))}
              {sources && sources.length === 0 && (
                <tr>
                  <td colSpan={4} className="px-3 py-6 text-center text-zinc-500">
                    Chưa có nguồn nào.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}
