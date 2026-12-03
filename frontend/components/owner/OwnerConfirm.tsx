"use client";

import { use, useCallback, useEffect, useState } from "react";
import { EventView, SourcePanel } from "@/components/admin/SourceViews";
import { FormMessage } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { AwaitingRow, ConfirmDetail, Decision, DiffLine, LineKind } from "@/lib/types/owner";
import { type EventDraft, formatDateTime, PROPOSAL_TYPE_LABEL } from "@/lib/types/pipeline";
import { formatDays, formatPrice } from "@/lib/venue/format";

const KIND_LABEL: Record<LineKind, string> = {
  ADDED: "Khung giá mới",
  CHANGED: "Đổi giá",
  REMOVED: "Bỏ khung giá",
  ROOM_TYPE_ADDED: "Loại phòng mới",
  ROOM_TYPE_CHANGED: "Đổi sức chứa",
};
const cell = "w-24 rounded border border-zinc-300 bg-transparent px-2 py-1 text-sm disabled:opacity-50 dark:border-zinc-700";

/** Changes read from the owner's posts, waiting for line-by-line confirmation. */
export default function OwnerConfirm({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { authRequest } = useAuth();
  const [rows, setRows] = useState<AwaitingRow[] | null>(null);
  const [reload, setReload] = useState(0);
  const [done, setDone] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    authRequest<AwaitingRow[]>(`/owner/venues/${id}/proposals`)
      .then((r) => !cancelled && setRows(r))
      .catch(() => !cancelled && setRows([]));
    return () => {
      cancelled = true;
    };
  }, [authRequest, id, reload]);

  const finished = useCallback((text: string) => {
    setDone(text);
    setReload((r) => r + 1);
  }, []);

  if (rows === null) return <p className="text-sm text-zinc-500">Đang tải…</p>;

  return (
    <div className="flex flex-col gap-6">
      {done && <FormMessage tone="success">{done}</FormMessage>}
      {rows.length === 0 ? (
        <p className="text-sm text-zinc-500">Không có thay đổi nào chờ xác nhận.</p>
      ) : (
        rows.map((r) => <ProposalCard key={r.id} venueId={id} row={r} onDone={finished} />)
      )}
    </div>
  );
}

type Choice = { action: "ACCEPT" | "DROP"; price: string; min: string; max: string };

function ProposalCard({ venueId, row, onDone }: { venueId: string; row: AwaitingRow; onDone: (text: string) => void }) {
  const { authRequest } = useAuth();
  const [detail, setDetail] = useState<ConfirmDetail | null>(null);
  const [choices, setChoices] = useState<Record<string, Choice>>({});
  const [event, setEvent] = useState<EventDraft | null>(null);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    authRequest<ConfirmDetail>(`/owner/venues/${venueId}/proposals/${row.id}`)
      .then((d) => {
        if (cancelled) return;
        setDetail(d);
        setChoices(Object.fromEntries(d.lines.map((l) => [l.key, initialChoice(l)])));
        setEvent(d.event as EventDraft | null);
      })
      .catch((err) => !cancelled && setError(err instanceof ApiError ? err.message : "Không tải được thay đổi"));
    return () => {
      cancelled = true;
    };
  }, [authRequest, venueId, row.id, reload]);

  async function send(path: "confirm" | "dismiss") {
    if (!detail) return;
    setPending(true);
    setError(null);
    try {
      const body =
        path === "dismiss"
          ? undefined
          : {
              venueVersion: detail.venueVersion,
              decisions: detail.lines.map((l) => toDecision(l, choices[l.key])),
              event: detail.type === "EVENT" ? event : null,
            };
      const result = await authRequest<{ status: string; accepted: number; total: number }>(
        `/owner/venues/${venueId}/proposals/${row.id}/${path}`,
        { method: "POST", body },
      );
      onDone(
        path === "dismiss"
          ? "Đã bỏ qua thay đổi."
          : detail.type === "EVENT"
            ? "Đã đăng sự kiện lên trang quán."
            : result.accepted > 0
              ? `Đã cập nhật bảng giá (${result.accepted}/${result.total} thay đổi).`
              : "Không có thay đổi nào được áp dụng.",
      );
    } catch (err) {
      const code = err instanceof ApiError ? err.code : null;
      if (code === "VENUE_VERSION_CONFLICT" || code === "PROPOSAL_LINES_CHANGED") {
        // data changed underneath: recompute the lines
        setError("Thông tin quán vừa thay đổi nên các dòng đã được so lại. Kiểm tra rồi xác nhận lại.");
        setReload((r) => r + 1);
      } else if (code === "PROPOSAL_ESCALATED" || code === "PROPOSAL_ALREADY_REVIEWED") {
        onDone(err instanceof ApiError ? err.message : "");
      } else {
        setError(err instanceof ApiError ? err.message : "Gửi thất bại, vui lòng thử lại");
      }
    } finally {
      setPending(false);
    }
  }

  const set = (key: string, patch: Partial<Choice>) => setChoices((c) => ({ ...c, [key]: { ...c[key], ...patch } }));

  return (
    <article className="grid gap-6 rounded-xl border border-zinc-200 p-5 lg:grid-cols-[2fr_3fr] dark:border-zinc-800">
      <div className="flex flex-col gap-2">
        <p className="text-xs text-zinc-500">
          Gửi lúc {formatDateTime(row.createdAt)} · tự chuyển cho quản trị viên duyệt sau {formatDateTime(row.escalatesAt)}
        </p>
        {detail ? <SourcePanel source={detail.source} filePath={detail.source?.hasFile ? `/owner/venues/${venueId}/sources/${detail.source.id}/file` : null} /> : null}
      </div>

      <div className="flex flex-col gap-4">
        <h2 className="text-lg font-semibold">
          {PROPOSAL_TYPE_LABEL[row.type]}
          {row.summary && <span className="ml-2 text-sm font-normal text-zinc-500">{row.summary}</span>}
        </h2>
        {error && <FormMessage tone="error">{error}</FormMessage>}
        {!detail ? (
          !error && <p className="text-sm text-zinc-500">Đang tải…</p>
        ) : detail.type === "EVENT" ? (
          event && <EventView draft={event} current={[]} editable={!pending} onChange={setEvent} />
        ) : detail.lines.length === 0 ? (
          <p className="text-sm text-zinc-500">Bảng giá hiện tại đã giống nội dung bài, không còn gì cần xác nhận.</p>
        ) : (
          <table className="w-full text-sm">
            <thead className="text-left text-xs text-zinc-500">
              <tr>
                <th className="py-1 font-medium">Thay đổi</th>
                <th className="py-1 font-medium">Hiện tại</th>
                <th className="py-1 font-medium">Mới</th>
                <th className="py-1 font-medium">Áp dụng?</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-zinc-100 dark:divide-zinc-900">
              {detail.lines.map((l) => {
                const c = choices[l.key];
                if (!c) return null;
                const off = c.action === "DROP" || pending;
                return (
                  <tr key={l.key} className={c.action === "DROP" ? "opacity-60" : undefined}>
                    <td className="py-2 pr-2">
                      <span className="block font-medium">{KIND_LABEL[l.kind]}</span>
                      <span className="text-zinc-500">
                        {l.roomType}
                        {l.days && ` · ${formatDays(l.days)} ${l.start?.slice(0, 5)}–${l.end?.slice(0, 5)}`}
                      </span>
                    </td>
                    <td className="py-2 pr-2 text-zinc-500">{oldValue(l)}</td>
                    <td className="py-2 pr-2">
                      {l.kind === "ADDED" || l.kind === "CHANGED" ? (
                        <input type="number" min={0} step={1000} className={cell} value={c.price} disabled={off} onChange={(e) => set(l.key, { price: e.target.value })} aria-label="Giá mỗi giờ" />
                      ) : l.kind === "REMOVED" ? (
                        <span>Không còn</span>
                      ) : (
                        <span className="flex items-center gap-1">
                          <input type="number" min={1} max={50} className={`${cell} w-16`} value={c.min} disabled={off} onChange={(e) => set(l.key, { min: e.target.value })} aria-label="Tối thiểu" />–
                          <input type="number" min={1} max={50} className={`${cell} w-16`} value={c.max} disabled={off} onChange={(e) => set(l.key, { max: e.target.value })} aria-label="Tối đa" />
                          người
                        </span>
                      )}
                    </td>
                    <td className="py-2">
                      <select className={cell} value={c.action} disabled={pending} onChange={(e) => set(l.key, { action: e.target.value as Choice["action"] })} aria-label="Áp dụng">
                        <option value="ACCEPT">Chấp nhận</option>
                        <option value="DROP">Bỏ</option>
                      </select>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
        {detail && detail.problems.length > 0 && (
          <ul className="list-disc pl-5 text-sm text-amber-700">
            {detail.problems.map((p) => (
              <li key={p}>{p}</li>
            ))}
          </ul>
        )}
        {detail && (
          <div className="flex flex-wrap gap-3">
            <button type="button" disabled={pending} onClick={() => send("confirm")} className="rounded-lg bg-zinc-900 px-4 py-2 text-sm font-semibold text-white disabled:opacity-60 dark:bg-zinc-100 dark:text-zinc-900">
              {detail.type === "EVENT" ? "Đăng sự kiện" : "Xác nhận"}
            </button>
            <button type="button" disabled={pending} onClick={() => send("dismiss")} className="rounded-lg border border-zinc-300 px-4 py-2 text-sm dark:border-zinc-700">
              Bỏ qua tất cả
            </button>
          </div>
        )}
      </div>
    </article>
  );
}

function initialChoice(l: DiffLine): Choice {
  return {
    action: "ACCEPT",
    price: l.newPrice != null ? String(l.newPrice) : "",
    min: l.newMin != null ? String(l.newMin) : "",
    max: l.newMax != null ? String(l.newMax) : "",
  };
}

function toDecision(l: DiffLine, c: Choice): Decision {
  const num = (v: string) => (v.trim() === "" ? null : Number(v));
  if (c.action === "DROP") return { key: l.key, action: "DROP" };
  return {
    key: l.key,
    action: "ACCEPT",
    pricePerHour: l.kind === "ADDED" || l.kind === "CHANGED" ? num(c.price) : null,
    minCapacity: l.kind.startsWith("ROOM_TYPE") ? num(c.min) : null,
    maxCapacity: l.kind.startsWith("ROOM_TYPE") ? num(c.max) : null,
  };
}

function oldValue(l: DiffLine): string {
  if (l.kind === "ADDED" || l.kind === "ROOM_TYPE_ADDED") return "—";
  if (l.kind === "ROOM_TYPE_CHANGED") return `${l.oldMin ?? "?"}–${l.oldMax ?? "?"} người`;
  return l.oldPrice != null ? `${formatPrice(l.oldPrice)}/giờ` : "—";
}
