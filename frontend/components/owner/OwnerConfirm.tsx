"use client";

import { CircleCheckBig } from "lucide-react";
import { use, useCallback, useEffect, useState } from "react";
import { toast } from "sonner";
import { SourcePanel } from "@/components/admin/SourceViews";
import { EmptyState } from "@/components/common/EmptyState";
import { SkeletonRows } from "@/components/common/Loading";
import { Notice } from "@/components/common/Notice";
import { ResponsiveDialog } from "@/components/common/ResponsiveDialog";
import { Button } from "@/components/ui/button";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { AwaitingRow, ConfirmDetail, Decision, DiffLine } from "@/lib/types/owner";
import { type EventDraft, formatDateTime } from "@/lib/types/pipeline";
import { formatDate } from "@/lib/venue/format";
import { type Action, type Choice, EventCard, HoursCard, PriceLineCard } from "./confirm/ChangeCards";
import { OWNER_VENUES_CHANGED } from "./useOwnedVenues";

/** One proposal with the owner's answers: per line for a price list, as a whole for an event or opening hours. */
type Item = {
  row: AwaitingRow;
  detail: ConfirmDetail | null;
  error: string | null;
  choices: Record<string, Choice>;
  whole: Action;
  event: EventDraft | null;
};

const isPrice = (d: ConfirmDetail) => d.type === "PRICE_LIST";

function itemOf(row: AwaitingRow, detail: ConfirmDetail | null, error: string | null = null): Item {
  return {
    row,
    detail,
    error,
    choices: Object.fromEntries((detail?.lines ?? []).map((l) => [l.key, initialChoice(l)])),
    // an invalid schedule cannot be applied
    whole: detail?.type === "OPENING_HOURS" && detail.problems.length > 0 ? "DROP" : "ACCEPT",
    event: (detail?.event as EventDraft | null) ?? null,
  };
}

/** How many changes a proposal holds and how many the owner keeps. */
function counts(item: Item): { total: number; accepted: number } {
  if (!item.detail) return { total: 0, accepted: 0 };
  if (!isPrice(item.detail)) return { total: 1, accepted: item.whole === "ACCEPT" ? 1 : 0 };
  const lines = item.detail.lines;
  return { total: lines.length, accepted: lines.filter((l) => item.choices[l.key]?.action === "ACCEPT").length };
}

/**
 * Changes read from the owner's posts: one card per change (old → new) with "Chấp nhận / Bỏ", then one
 * "Xác nhận" that answers every proposal in turn.
 */
export default function OwnerConfirm({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { authRequest } = useAuth();
  const [items, setItems] = useState<Item[] | null>(null);
  const [pending, setPending] = useState(false);
  const [source, setSource] = useState<ConfirmDetail | null>(null);
  const [reload, setReload] = useState(0);

  const loadDetail = useCallback((rowId: number) => authRequest<ConfirmDetail>(`/owner/venues/${id}/proposals/${rowId}`), [authRequest, id]);

  useEffect(() => {
    let cancelled = false;
    authRequest<AwaitingRow[]>(`/owner/venues/${id}/proposals`)
      .then((rows) =>
        Promise.all(
          rows.map((r) =>
            loadDetail(r.id)
              .then((d) => itemOf(r, d))
              .catch((err) => itemOf(r, null, err instanceof ApiError ? err.message : "Không tải được thay đổi")),
          ),
        ),
      )
      .then((list) => !cancelled && setItems(list))
      .catch(() => !cancelled && setItems([]));
    return () => {
      cancelled = true;
    };
  }, [authRequest, id, loadDetail, reload]);

  const update = (rowId: number, patch: Partial<Item>) =>
    setItems((list) => list?.map((it) => (it.row.id === rowId ? { ...it, ...patch } : it)) ?? null);
  const setChoice = (it: Item, key: string, patch: Partial<Choice>) =>
    update(it.row.id, { choices: { ...it.choices, [key]: { ...it.choices[key], ...patch } } });
  const setAll = (action: Action) =>
    setItems(
      (list) =>
        list?.map((it) => ({
          ...it,
          whole: it.detail?.type === "OPENING_HOURS" && it.detail.problems.length > 0 ? "DROP" : action,
          choices: Object.fromEntries(Object.entries(it.choices).map(([k, v]) => [k, { ...v, action }])),
        })) ?? null,
    );

  /** Answers the proposals one by one; stops at the first that needs another look. */
  async function confirmAll() {
    if (!items) return;
    setPending(true);
    let done = 0;
    let applied = 0;
    try {
      for (const it of items) {
        if (!it.detail) continue;
        // nothing kept (or nothing left to compare) closes the proposal as dismissed
        const { accepted } = counts(it);
        try {
          // every confirm bumps the venue version, so take the current one; a price list is compared again
          const fresh = await loadDetail(it.row.id);
          if (isPrice(fresh) && !sameLines(fresh.lines, it.detail.lines)) {
            update(it.row.id, {
              ...itemOf(it.row, fresh),
              error: "Thông tin quán vừa thay đổi nên các dòng đã được so lại. Kiểm tra rồi xác nhận lại.",
            });
            break;
          }
          if (accepted === 0) {
            await authRequest(`/owner/venues/${id}/proposals/${it.row.id}/dismiss`, { method: "POST" });
          } else {
            await authRequest(`/owner/venues/${id}/proposals/${it.row.id}/confirm`, {
              method: "POST",
              body: {
                venueVersion: fresh.venueVersion,
                decisions: isPrice(fresh) ? fresh.lines.map((l) => toDecision(l, it.choices[l.key])) : [],
                event: fresh.type === "EVENT" ? it.event : null,
              },
            });
            applied += accepted;
          }
          done++;
        } catch (err) {
          const code = err instanceof ApiError ? err.code : null;
          if (code === "PROPOSAL_ESCALATED" || code === "PROPOSAL_ALREADY_REVIEWED") continue;
          update(it.row.id, { error: err instanceof ApiError ? err.message : "Gửi thất bại, vui lòng thử lại" });
          break;
        }
      }
    } finally {
      setPending(false);
      if (done > 0) {
        toast.success(applied > 0 ? `Đã áp dụng ${applied} thay đổi lên trang quán.` : "Đã bỏ qua các thay đổi.");
        window.dispatchEvent(new Event(OWNER_VENUES_CHANGED));
        setReload((r) => r + 1);
      }
    }
  }

  const all = (items ?? []).map(counts);
  const total = all.reduce((n, c) => n + c.total, 0);
  const accepted = all.reduce((n, c) => n + c.accepted, 0);

  return (
    <div className="mx-auto flex w-full max-w-[880px] flex-col gap-8">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div className="flex flex-col gap-1">
          <h1 className="text-[28px] leading-[34px] font-semibold tracking-[-0.01em] md:text-[32px] md:leading-[38px]">Thay đổi chờ xác nhận</h1>
          <p className="text-text-secondary">
            Dòng bị “Bỏ” không hiện trên trang quán; dòng chấp nhận được gắn nhãn “Quán đã xác nhận”. Quá hạn, thay đổi chuyển cho quản trị viên
            duyệt.
          </p>
        </div>
        {total > 1 && (
          <div className="flex gap-4">
            <Button variant="link" className="h-auto px-0" onClick={() => setAll("ACCEPT")} disabled={pending}>
              Chấp nhận tất cả
            </Button>
            <Button variant="link" className="h-auto px-0" onClick={() => setAll("DROP")} disabled={pending}>
              Bỏ tất cả
            </Button>
          </div>
        )}
      </div>

      {items === null ? (
        <SkeletonRows rows={3} />
      ) : items.length === 0 ? (
        <EmptyState
          icon={CircleCheckBig}
          title="Không có thay đổi nào chờ xác nhận"
          description="Khi AI đọc được thông tin mới từ fanpage hoặc bài bạn gửi, thay đổi sẽ hiện ở đây."
        />
      ) : (
        items.map((it) => (
          <section key={it.row.id} className="flex flex-col gap-4" aria-label={it.row.summary ?? "Thay đổi"}>
            <p className="text-sm text-text-secondary">
              AI đọc từ bài {it.detail?.source ? `ngày ${formatDate(it.detail.source.postedAt ?? it.detail.source.collectedAt)}` : "đã gửi"}
              {it.detail?.source && (
                <>
                  {" · "}
                  <button
                    type="button"
                    className="cursor-pointer font-semibold text-foreground underline underline-offset-2"
                    onClick={() => setSource(it.detail)}
                  >
                    Xem bài gốc
                  </button>
                </>
              )}
              {" · "}tự chuyển cho quản trị viên sau <span className="tabular-nums">{formatDateTime(it.row.escalatesAt)}</span>
            </p>
            {it.error && <Notice tone="danger">{it.error}</Notice>}
            {!it.detail ? (
              !it.error && <SkeletonRows rows={2} />
            ) : it.detail.type === "EVENT" ? (
              it.event && (
                <EventCard
                  event={it.event}
                  onChange={(event) => update(it.row.id, { event })}
                  action={it.whole}
                  onAction={(whole) => update(it.row.id, { whole })}
                  disabled={pending}
                />
              )
            ) : it.detail.type === "OPENING_HOURS" ? (
              <HoursCard
                current={it.detail.currentHours ?? []}
                proposed={it.detail.proposedHours ?? []}
                problems={it.detail.problems}
                action={it.whole}
                onAction={(whole) => update(it.row.id, { whole })}
                disabled={pending}
              />
            ) : it.detail.lines.length === 0 ? (
              <p className="rounded-card border border-dashed border-border-input p-6 text-text-secondary">
                Bảng giá hiện tại đã giống nội dung bài, không còn gì cần xác nhận.
              </p>
            ) : (
              <>
                {it.detail.lines.map((l) =>
                  it.choices[l.key] ? (
                    <PriceLineCard key={l.key} line={l} choice={it.choices[l.key]} onChange={(p) => setChoice(it, l.key, p)} disabled={pending} />
                  ) : null,
                )}
                {it.detail.problems.length > 0 && (
                  <Notice tone="warning">
                    <ul className="list-disc pl-4">
                      {it.detail.problems.map((p) => (
                        <li key={p}>{p}</li>
                      ))}
                    </ul>
                  </Notice>
                )}
              </>
            )}
          </section>
        ))
      )}

      {items?.some((it) => it.detail) && (
        <div className="sticky bottom-0 z-20 -mx-5 flex flex-wrap items-center justify-between gap-3 border-t border-divider bg-background px-5 py-4 max-md:bottom-16 md:mx-0 md:px-0">
          <span className="text-sm text-text-secondary tabular-nums" role="status">
            {total} thay đổi · chấp nhận {accepted} · bỏ {total - accepted}
          </span>
          <Button variant="tool" size="lg" loading={pending} onClick={() => void confirmAll()}>
            Xác nhận
          </Button>
        </div>
      )}

      <ResponsiveDialog open={source != null} onOpenChange={(o) => !o && setSource(null)} title="Bài gốc" className="sm:max-w-[560px]">
        {source && (
          <SourcePanel source={source.source} filePath={source.source?.hasFile ? `/owner/venues/${id}/sources/${source.source.id}/file` : null} />
        )}
      </ResponsiveDialog>
    </div>
  );
}

const sameLines = (a: DiffLine[], b: DiffLine[]) =>
  a.length === b.length &&
  a.every((l, i) => l.key === b[i].key && l.oldPrice === b[i].oldPrice && l.oldMin === b[i].oldMin && l.oldMax === b[i].oldMax);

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
