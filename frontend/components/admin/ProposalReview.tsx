"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { use, useEffect, useState } from "react";
import { Confidence } from "@/components/admin/ProposalQueue";
import LazyCompareMap from "@/components/admin/LazyCompareMap";
import PriceDraftEditor from "@/components/admin/PriceDraftEditor";
import { FormMessage } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import {
  type AddressDraft,
  type CurrentEvent,
  EVENT_TYPE_LABEL,
  type EventDraft,
  formatDate,
  formatDateTime,
  type MergeDraft,
  type PriceDraft,
  PROPOSAL_TYPE_LABEL,
  type ProposalDetail,
  type SourceBrief,
  type VenueBrief,
} from "@/lib/types/pipeline";

type Loaded = { id: string; detail?: ProposalDetail; error?: string };

/** Trang duyệt một đề xuất: nguồn gốc bên trái, nội dung đề xuất (sửa được) và dữ liệu hiện tại bên phải. */
export default function ProposalReview({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { authRequest } = useAuth();
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    authRequest<ProposalDetail>(`/admin/proposals/${encodeURIComponent(id)}`)
      .then((detail) => !cancelled && setLoaded({ id, detail }))
      .catch((e: unknown) => !cancelled && setLoaded({ id, error: e instanceof ApiError ? e.message : "Không tải được đề xuất" }));
    return () => {
      cancelled = true;
    };
  }, [authRequest, id, reload]);

  if (loaded?.id !== id) return <p className="text-sm text-zinc-500">Đang tải…</p>;
  if (!loaded.detail) return <p role="alert" className="text-sm text-red-600">{loaded.error}</p>;
  const d = loaded.detail;
  return (
    // key: sau khi duyệt/từ chối hoặc dữ liệu quán đổi thì dựng lại phần sửa
    <ReviewBody key={`${d.id}-${d.status}-${d.venue.dataVersion}`} detail={d} onReload={() => setReload((r) => r + 1)} />
  );
}

function ReviewBody({ detail: d, onReload }: { detail: ProposalDetail; onReload: () => void }) {
  const { authRequest } = useAuth();
  const router = useRouter();
  const open = d.status === "PENDING" || d.status === "AWAITING_OWNER";
  const [content, setContent] = useState<unknown>(d.content);
  const [edited, setEdited] = useState(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<{ text: string; problems?: string[] } | null>(null);
  const [rejecting, setRejecting] = useState(false);
  const [note, setNote] = useState("");

  const change = (c: unknown) => {
    setContent(c);
    setEdited(true);
  };

  async function approve() {
    setPending(true);
    setError(null);
    try {
      await authRequest(`/admin/proposals/${d.id}/approve`, {
        method: "POST",
        body: { venueVersion: d.venue.dataVersion, ...(edited ? { content } : {}) },
      });
      router.push("/admin/proposals");
    } catch (e) {
      setPending(false);
      if (!(e instanceof ApiError)) return setError({ text: "Duyệt thất bại, vui lòng thử lại" });
      const problems = (e.body as { problems?: string[] } | undefined)?.problems;
      setError({ text: e.message, problems });
      // tự từ chối theo quy tắc 30 ngày, hoặc dữ liệu đã đổi: tải lại để thấy trạng thái mới
      if (["PROPOSAL_AUTO_REJECTED", "PROPOSAL_ALREADY_REVIEWED", "VENUE_VERSION_CONFLICT"].includes(e.code)) onReload();
    }
  }

  async function reject(e: React.FormEvent) {
    e.preventDefault();
    setPending(true);
    setError(null);
    try {
      await authRequest(`/admin/proposals/${d.id}/reject`, { method: "POST", body: { note } });
      router.push("/admin/proposals");
    } catch (err) {
      setPending(false);
      setError({ text: err instanceof ApiError ? (err.fieldErrors.note ?? err.message) : "Từ chối thất bại" });
    }
  }

  return (
    <div className="flex flex-col gap-6">
      <header className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <Link href="/admin/proposals" className="text-sm text-zinc-500 hover:underline">
            ← Hàng đợi
          </Link>
          <h1 className="text-2xl font-bold tracking-tight">
            {PROPOSAL_TYPE_LABEL[d.type]}: {d.venue.name}
          </h1>
          <p className="mt-1 flex flex-wrap items-center gap-3 text-sm text-zinc-500">
            <Confidence value={d.confidence} />
            <span>
              {d.model} · {d.promptVersion}
            </span>
            <span>Tạo {formatDateTime(d.createdAt)}</span>
            <Link href={`/venues/${d.venue.slug}`} target="_blank" className="underline">
              Trang quán
            </Link>
          </p>
        </div>
        {!open && (
          <div className="rounded-lg border border-zinc-200 px-3 py-2 text-sm dark:border-zinc-800">
            <div className="font-semibold">{d.status === "APPROVED" ? "Đã duyệt" : "Đã từ chối"}</div>
            <div className="text-zinc-500">
              {d.reviewerEmail} · {formatDateTime(d.reviewedAt)}
            </div>
            {d.reviewNote && <div className="mt-1 max-w-sm">{d.reviewNote}</div>}
          </div>
        )}
      </header>

      {open && d.guard && (
        <FormMessage tone="error">
          {d.guard} Bấm duyệt sẽ tự động từ chối đề xuất này.
        </FormMessage>
      )}
      {open && d.stale && (
        <p className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800 dark:border-amber-900 dark:bg-amber-950 dark:text-amber-300">
          Dữ liệu quán đã thay đổi sau khi tạo đề xuất (phiên bản {d.baseVersion} → {d.venue.dataVersion}). Cột “hiện tại” bên dưới là dữ liệu mới nhất, so sánh lại trước khi duyệt.
        </p>
      )}
      {open && d.problems.length > 0 && (
        <div className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-900 dark:border-amber-900 dark:bg-amber-950 dark:text-amber-200">
          <p className="font-semibold">Kiểm tra quy tắc phát hiện:</p>
          <ul className="list-inside list-disc">
            {d.problems.map((p, i) => (
              <li key={i}>{p}</li>
            ))}
          </ul>
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]">
        <SourcePanel source={d.source} />
        <section className="flex flex-col gap-4 rounded-xl border border-zinc-200 p-4 dark:border-zinc-800">
          {d.type === "PRICE_LIST" && (
            <PriceDraftEditor draft={content as PriceDraft} current={(d.current as PriceDraft | null) ?? null} editable={open && !pending} onChange={change} />
          )}
          {d.type === "EVENT" && (
            <EventView draft={content as EventDraft} current={(d.current as { events: CurrentEvent[] } | null)?.events ?? []} editable={open && !pending} onChange={change} />
          )}
          {d.type === "ADDRESS" && <AddressView draft={content as AddressDraft} current={d.current as AddressCurrent} />}
          {d.type === "MERGE" && <MergeView draft={content as MergeDraft} current={d.current as { keep: VenueBrief | null; merge: VenueBrief | null }} />}
        </section>
      </div>

      {open && (
        <div className="sticky bottom-0 flex flex-col gap-3 border-t border-zinc-200 bg-white/95 py-3 backdrop-blur dark:border-zinc-800 dark:bg-zinc-950/95">
          {error && (
            <FormMessage tone="error">
              {error.text}
              {error.problems && (
                <span className="mt-1 block">
                  {error.problems.map((p, i) => (
                    <span key={i} className="block">
                      • {p}
                    </span>
                  ))}
                </span>
              )}
            </FormMessage>
          )}
          {rejecting ? (
            <form onSubmit={reject} className="flex flex-wrap items-center gap-2">
              <input
                autoFocus
                value={note}
                onChange={(e) => setNote(e.target.value)}
                maxLength={500}
                placeholder="Lý do từ chối (bắt buộc), ví dụ: ảnh cũ năm 2024"
                aria-label="Lý do từ chối"
                className="min-w-64 flex-1 rounded-lg border border-zinc-300 bg-transparent px-3 py-2 text-sm dark:border-zinc-700"
              />
              <button type="submit" disabled={pending || note.trim() === ""} className="rounded-lg bg-red-600 px-4 py-2 text-sm font-semibold text-white hover:bg-red-700 disabled:opacity-50">
                Xác nhận từ chối
              </button>
              <button type="button" onClick={() => setRejecting(false)} className="text-sm underline">
                Hủy
              </button>
            </form>
          ) : (
            <div className="flex flex-wrap items-center gap-3">
              <button type="button" onClick={approve} disabled={pending} className="rounded-lg bg-zinc-900 px-4 py-2 text-sm font-semibold text-white hover:bg-zinc-700 disabled:cursor-wait disabled:opacity-60 dark:bg-zinc-100 dark:text-zinc-900">
                {pending ? "Đang xử lý…" : edited ? "Duyệt bản đã sửa" : "Duyệt"}
              </button>
              <button type="button" onClick={() => setRejecting(true)} disabled={pending} className="rounded-lg border border-zinc-300 px-4 py-2 text-sm font-semibold hover:bg-zinc-100 dark:border-zinc-700 dark:hover:bg-zinc-800">
                Từ chối
              </button>
              {edited && (
                <button
                  type="button"
                  onClick={() => {
                    setContent(d.content);
                    setEdited(false);
                  }}
                  className="text-sm text-zinc-500 underline"
                >
                  Bỏ thay đổi
                </button>
              )}
              <span className="ml-auto text-xs text-zinc-500">Duyệt áp dụng ngay lên trang quán và ghi nhật ký.</span>
            </div>
          )}
        </div>
      )}
    </div>
  );
}

function SourcePanel({ source }: { source: SourceBrief | null }) {
  const { authBlob } = useAuth();
  const [image, setImage] = useState<{ id: number; url?: string; error?: boolean } | null>(null);

  useEffect(() => {
    if (!source?.hasFile) return;
    let url: string | undefined;
    let cancelled = false;
    authBlob(`/admin/sources/${source.id}/file`)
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
  }, [authBlob, source?.hasFile, source?.id]);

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
            {/* ảnh tải qua token nên dùng blob URL, không qua bộ tối ưu ảnh của Next */}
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

function EventView({ draft, current, editable, onChange }: { draft: EventDraft; current: CurrentEvent[]; editable: boolean; onChange: (d: EventDraft) => void }) {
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

type AddressCurrent = { address: string | null; ward: string | null; lat: number | null; lng: number | null };

function AddressView({ draft, current }: { draft: AddressDraft; current: AddressCurrent }) {
  return (
    <div className="flex flex-col gap-3 text-sm">
      <dl className="grid grid-cols-[7rem_1fr] gap-x-3 gap-y-1">
        <dt className="text-zinc-500">Hiện tại</dt>
        <dd>{current.address ?? "—"}</dd>
        <dt className="text-zinc-500">Đề xuất</dt>
        <dd className="font-medium">{draft.address}</dd>
        <dt className="text-zinc-500">Phường</dt>
        <dd>
          {draft.ward ?? "—"}
          {draft.wardMatched ? <span className="ml-2 text-emerald-700">khớp phường đã khai</span> : current.ward && <span className="ml-2 text-amber-700">khác phường đã khai ({current.ward})</span>}
        </dd>
        <dt className="text-zinc-500">Tọa độ</dt>
        <dd>
          {draft.lat.toFixed(6)}, {draft.lng.toFixed(6)}
          {draft.movedMeters > 0 && <span className="ml-2 text-zinc-500">dịch {Math.round(draft.movedMeters)} m</span>}
          {draft.approximate && <span className="ml-2 text-amber-700">gần đúng (không tìm thấy số nhà)</span>}
        </dd>
        {draft.displayName && (
          <>
            <dt className="text-zinc-500">OpenStreetMap</dt>
            <dd className="text-zinc-500">{draft.displayName}</dd>
          </>
        )}
      </dl>
      <div className="h-80 overflow-hidden rounded-lg border border-zinc-200 dark:border-zinc-800">
        <LazyCompareMap
          before={current.lat != null && current.lng != null ? { lat: current.lat, lng: current.lng, label: "Vị trí hiện tại" } : null}
          after={{ lat: draft.lat, lng: draft.lng, label: "Đề xuất" }}
        />
      </div>
    </div>
  );
}

function MergeView({ draft, current }: { draft: MergeDraft; current: { keep: VenueBrief | null; merge: VenueBrief | null } }) {
  return (
    <div className="flex flex-col gap-3 text-sm">
      <p>
        Gộp <span className="font-semibold">{draft.mergeName}</span> vào <span className="font-semibold">{draft.keepName}</span>. Quán bị gộp chuyển sang trạng thái “đã gộp”, đường dẫn cũ tự chuyển sang quán giữ lại.
      </p>
      <p className="text-zinc-500">
        {draft.distanceMeters != null && `Cách nhau ${Math.round(draft.distanceMeters)} m · `}
        Tên giống {Math.round(draft.nameSimilarity * 100)}%{draft.samePhone && " · trùng số điện thoại"}
        {draft.reason && ` · ${draft.reason}`}
      </p>
      <div className="grid gap-3 sm:grid-cols-2">
        {(
          [
            ["Giữ lại", current.keep],
            ["Gộp vào quán bên cạnh", current.merge],
          ] as const
        ).map(([label, v]) => (
          <div key={label} className="rounded-lg border border-zinc-200 p-3 dark:border-zinc-800">
            <p className="text-xs font-semibold text-zinc-500 uppercase">{label}</p>
            {v ? (
              <dl className="mt-1 flex flex-col gap-0.5">
                <dt className="sr-only">Tên</dt>
                <dd className="font-semibold">
                  <Link href={`/venues/${v.slug}`} target="_blank" className="underline">
                    {v.name}
                  </Link>
                </dd>
                <dd>{v.address ?? "Chưa có địa chỉ"}</dd>
                <dd className="text-zinc-500">{v.phone ?? "Chưa có số điện thoại"}</dd>
                <dd className="text-zinc-500">{v.ownerEmail ? `Chủ quán: ${v.ownerEmail}` : "Chưa có chủ quán"}</dd>
                {v.status === "MERGED" && <dd className="text-red-600">Đã gộp trước đó</dd>}
              </dl>
            ) : (
              <p className="text-zinc-500">Không còn tồn tại.</p>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}
