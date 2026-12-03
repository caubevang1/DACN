"use client";

import Link from "next/link";
import { use, useEffect, useState } from "react";
import OwnerSubmitForm from "@/components/owner/OwnerSubmitForm";
import { useAuth } from "@/lib/auth/AuthProvider";
import { formatDateTime, JOB_STATUS_LABEL, SOURCE_RESULT_LABEL, type SourceRow } from "@/lib/types/pipeline";

/** "Gửi bài mới": the form plus the owner's recent posts and what the system made of them. */
export default function OwnerSubmit({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { authRequest } = useAuth();
  const [sources, setSources] = useState<SourceRow[] | null>(null);
  const [reload, setReload] = useState(0);

  const working = sources?.some((s) => s.jobStatus === "PENDING" || s.jobStatus === "RUNNING") ?? false;

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<{ items: SourceRow[] }>(`/owner/venues/${id}/sources`)
        .then((page) => !cancelled && setSources(page.items))
        .catch(() => {});
    void load();
    const timer = working ? setInterval(load, 3000) : undefined;
    return () => {
      cancelled = true;
      if (timer) clearInterval(timer);
    };
  }, [authRequest, id, reload, working]);

  return (
    <div className="grid gap-8 lg:grid-cols-2">
      <section className="flex flex-col gap-3">
        <p className="text-sm text-zinc-500">
          Đăng gì mới trên fanpage thì gửi vào đây. Hệ thống đọc bài, so với thông tin đang hiển thị rồi chỉ hỏi bạn những chỗ khác. Không có gì mới thì bạn không phải làm gì thêm.
        </p>
        <OwnerSubmitForm venueId={id} onSubmitted={() => setReload((r) => r + 1)} />
      </section>

      <section className="flex flex-col gap-3">
        <h2 className="text-lg font-semibold">Bài đã gửi</h2>
        {sources === null ? (
          <p className="text-sm text-zinc-500">Đang tải…</p>
        ) : sources.length === 0 ? (
          <p className="text-sm text-zinc-500">Chưa gửi bài nào.</p>
        ) : (
          <ul className="divide-y divide-zinc-200 rounded-xl border border-zinc-200 text-sm dark:divide-zinc-800 dark:border-zinc-800">
            {sources.map((s) => (
              <li key={s.id} className="flex flex-col gap-1 px-4 py-3">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-xs text-zinc-500">{formatDateTime(s.collectedAt)}</span>
                  {s.hasFile && <span className="rounded bg-zinc-100 px-1.5 text-xs dark:bg-zinc-800">có ảnh</span>}
                  <span className="ml-auto text-xs">
                    {s.jobStatus === "FAILED"
                      ? "Không đọc được, quản trị viên sẽ xem lại"
                      : s.result
                        ? SOURCE_RESULT_LABEL[s.result]
                        : s.jobStatus
                          ? JOB_STATUS_LABEL[s.jobStatus]
                          : ""}
                  </span>
                </div>
                {s.preview && <p className="line-clamp-2 text-zinc-600 dark:text-zinc-400">{s.preview}</p>}
                {s.pendingProposals > 0 && (
                  <Link href={`/owner/venues/${id}/confirm`} className="self-start font-medium underline">
                    {s.pendingProposals} thay đổi đang chờ xử lý
                  </Link>
                )}
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
