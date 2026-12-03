"use client";

import { useEffect, useState } from "react";
import { useAuth } from "@/lib/auth/AuthProvider";
import { type CurrentEvent, EVENT_TYPE_LABEL, type EventDraft, formatDate, formatDateTime, type SourceBrief } from "@/lib/types/pipeline";

/** Original post or image of a proposal; {@code filePath} is the token-protected file endpoint. */
export function SourcePanel({ source, filePath }: { source: SourceBrief | null; filePath: string | null }) {
  const { authBlob } = useAuth();
  const [image, setImage] = useState<{ id: number; url?: string; error?: boolean } | null>(null);

  useEffect(() => {
    if (!source?.hasFile || !filePath) return;
    let url: string | undefined;
    let cancelled = false;
    authBlob(filePath)
      .then((blob) => {
        url = URL.createObjectURL(blob);
        if (cancelled) URL.revokeObjectURL(url);
        else setImage({ id: source.id, url });
      })
      .catch(() => !cancelled && setImage({ id: source.id, error: true }));
    return () => {
      cancelled = true;
      if (url) URL.revokeObjectURL(url);
    };
  }, [authBlob, filePath, source?.hasFile, source?.id]);

  if (!source) {
    return (
      <section className="rounded-xl border border-dashed border-zinc-300 p-4 text-sm text-zinc-500 dark:border-zinc-700">
        Đề xuất do hệ thống tự tạo (không có ảnh hay bài gốc).
      </section>
    );
  }
  const shown = image?.id === source.id ? image : null;
  return (
    <section className="flex flex-col gap-3">
      <div className="text-sm">
        <span className="font-semibold">{source.kind === "IMAGE" ? "Ảnh bảng giá" : "Bài đăng"}</span>
        {source.officialFanpage && (
          <span className="ml-2 rounded bg-blue-100 px-1.5 py-0.5 text-xs text-blue-800 dark:bg-blue-950 dark:text-blue-300">fanpage chính thức</span>
        )}
        <div className="text-zinc-500">
          Đăng {source.postedAt ? formatDate(source.postedAt) : "không rõ ngày"} · thu thập {formatDateTime(source.collectedAt)}
        </div>
        {source.url && (
          <a href={source.url} target="_blank" rel="noopener noreferrer nofollow" className="break-all underline">
            {source.url}
          </a>
        )}
      </div>
      {source.contentText && (
        <blockquote className="max-h-80 overflow-auto rounded-lg border-l-4 border-zinc-300 bg-zinc-50 p-3 text-sm whitespace-pre-wrap dark:border-zinc-700 dark:bg-zinc-900">
          {source.contentText}
        </blockquote>
      )}
      {source.hasFile &&
        (shown?.url ? (
          <a href={shown.url} target="_blank" rel="noopener noreferrer" title="Mở ảnh cỡ gốc">
            {/* token-protected image, so a blob URL instead of next/image */}
            {/* eslint-disable-next-line @next/next/no-img-element */}
            <img src={shown.url} alt="Ảnh nguồn" className="w-full rounded-lg border border-zinc-200 dark:border-zinc-800" />
          </a>
        ) : shown?.error ? (
          <p className="text-sm text-red-600">Không tải được ảnh nguồn.</p>
        ) : (
          <div className="aspect-[3/4] w-full animate-pulse rounded-lg bg-zinc-100 dark:bg-zinc-900" aria-label="Đang tải ảnh" />
        ))}
    </section>
  );
}

const field = "rounded border border-zinc-300 bg-transparent px-2 py-1 text-sm disabled:border-transparent dark:border-zinc-700";

/** Editable event draft next to the events currently shown. */
export function EventView({ draft, current, editable, onChange }: { draft: EventDraft; current: CurrentEvent[]; editable: boolean; onChange: (d: EventDraft) => void }) {
  const set = (patch: Partial<EventDraft>) => onChange({ ...draft, ...patch });
  return (
    <div className="flex flex-col gap-3 text-sm">
      {draft.reason && <p className="text-zinc-500">Lý do mô hình: {draft.reason}</p>}
      <label className="flex flex-col gap-1">
        <span className="font-semibold">Loại</span>
        <select className={`${field} w-48`} value={draft.type} disabled={!editable} onChange={(e) => set({ type: e.target.value })}>
          {Object.entries(EVENT_TYPE_LABEL).map(([v, l]) => (
            <option key={v} value={v}>
              {l}
            </option>
          ))}
        </select>
      </label>
      <label className="flex flex-col gap-1">
        <span className="font-semibold">Tiêu đề</span>
        <input className={field} value={draft.title} maxLength={200} disabled={!editable} onChange={(e) => set({ title: e.target.value })} />
      </label>
      <label className="flex flex-col gap-1">
        <span className="font-semibold">Điều kiện</span>
        <textarea className={field} rows={2} value={draft.conditions ?? ""} disabled={!editable} onChange={(e) => set({ conditions: e.target.value || null })} />
      </label>
      <div className="flex flex-wrap gap-4">
        <label className="flex flex-col gap-1">
          <span className="font-semibold">Từ ngày</span>
          <input type="date" className={field} value={draft.startDate} disabled={!editable} onChange={(e) => set({ startDate: e.target.value })} />
        </label>
        <label className="flex flex-col gap-1">
          <span className="font-semibold">Đến ngày</span>
          <input type="date" className={field} value={draft.endDate} disabled={!editable} onChange={(e) => set({ endDate: e.target.value, endGuessed: false })} />
        </label>
      </div>
      {draft.endGuessed && <p className="text-xs text-amber-700">Bài không ghi ngày kết thúc: hệ thống tạm đặt 30 ngày, trang quán sẽ ghi “dự kiến”.</p>}
      <div>
        <p className="font-semibold">Sự kiện đang hiển thị ở quán</p>
        {current.length === 0 ? (
          <p className="text-zinc-500">Chưa có.</p>
        ) : (
          <ul className="list-inside list-disc text-zinc-600 dark:text-zinc-400">
            {current.map((e) => (
              <li key={e.id}>
                {EVENT_TYPE_LABEL[e.type] ?? e.type}: {e.title} ({formatDate(e.startDate)} – {formatDate(e.endDate)})
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}
