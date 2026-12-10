"use client";

import { Check, ChevronLeft, ChevronRight, ExternalLink, ServerCog } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { use, useCallback, useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { AdminPage } from "@/components/admin/AdminPage";
import PriceDraftEditor from "@/components/admin/PriceDraftEditor";
import { type AddressCurrent, AddressView, HoursView, MergeView } from "@/components/admin/ProposalViews";
import { EventView, SourcePanel } from "@/components/admin/SourceViews";
import { adminSummaryChanged } from "@/components/admin/useAdminSummary";
import { type Neighbors, useProposalNeighbors } from "@/components/admin/useProposalNeighbors";
import { ConfidenceMeter } from "@/components/common/ConfidenceMeter";
import { Field } from "@/components/common/Field";
import { Loading } from "@/components/common/Loading";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { toSaveError, type SaveError } from "@/lib/api/saveError";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import {
  type AddressDraft,
  type CurrentEvent,
  type EventDraft,
  formatDateTime,
  type MergeDraft,
  type PriceDraft,
  PROPOSAL_TYPE_LABEL,
  type ProposalDetail,
  type ProposalType,
  type VenueBrief,
} from "@/lib/types/pipeline";
import { proposalStatus } from "@/lib/ui/status";

type Loaded = { id: string; detail?: ProposalDetail; error?: string };

const HEADING: Record<ProposalType, string> = {
  PRICE_LIST: "So sánh bảng giá",
  EVENT: "Sự kiện đề xuất",
  OPENING_HOURS: "So sánh giờ mở cửa",
  ADDRESS: "Vị trí",
  MERGE: "Gộp quán",
};

/** Review page: source on the left, editable proposal and current data on the right, decisions in a sticky bar. */
export default function ProposalReview({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { authRequest } = useAuth();
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const [reload, setReload] = useState(0);
  const neighbors = useProposalNeighbors(Number(id));

  useEffect(() => {
    let cancelled = false;
    authRequest<ProposalDetail>(`/admin/proposals/${encodeURIComponent(id)}`)
      .then((detail) => !cancelled && setLoaded({ id, detail }))
      .catch((e: unknown) => !cancelled && setLoaded({ id, error: e instanceof ApiError ? e.message : "Không tải được đề xuất" }));
    return () => {
      cancelled = true;
    };
  }, [authRequest, id, reload]);

  const back = { href: "/admin/proposals", label: "Đề xuất" };
  if (loaded?.id !== id) {
    return (
      <AdminPage title="Đề xuất" back={back}>
        <Loading />
      </AdminPage>
    );
  }
  if (!loaded.detail) {
    return (
      <AdminPage title="Đề xuất" back={back}>
        <Notice tone="danger">{loaded.error}</Notice>
      </AdminPage>
    );
  }
  const d = loaded.detail;
  return (
    // key: rebuild the editor after review or when the venue data changes
    <ReviewBody key={`${d.id}-${d.status}-${d.venue.dataVersion}`} detail={d} neighbors={neighbors} onReload={() => setReload((r) => r + 1)} />
  );
}

function ReviewBody({ detail: d, neighbors, onReload }: { detail: ProposalDetail; neighbors: Neighbors; onReload: () => void }) {
  const { authRequest } = useAuth();
  const router = useRouter();
  const open = d.status === "PENDING" || d.status === "AWAITING_OWNER";
  const [content, setContent] = useState<unknown>(d.content);
  const [edited, setEdited] = useState(false);
  const [pending, setPending] = useState<"approve" | "reject" | null>(null);
  const [error, setError] = useState<SaveError | null>(null);
  const [rejecting, setRejecting] = useState(false);
  const [note, setNote] = useState("");
  const noteRef = useRef<HTMLInputElement>(null);

  const change = (c: unknown) => {
    setContent(c);
    setEdited(true);
  };

  /** After a decision: the next pending proposal, or back to the queue. */
  const moveOn = useCallback(() => {
    adminSummaryChanged();
    router.push(neighbors.next != null ? `/admin/proposals/${neighbors.next}` : "/admin/proposals");
  }, [neighbors.next, router]);

  const approve = useCallback(async () => {
    setPending("approve");
    setError(null);
    try {
      await authRequest(`/admin/proposals/${d.id}/approve`, {
        method: "POST",
        body: { venueVersion: d.venue.dataVersion, ...(edited ? { content } : {}) },
      });
      toast.success(edited ? "Đã duyệt bản đã sửa." : "Đã duyệt đề xuất.");
      moveOn();
    } catch (e) {
      setPending(null);
      setError(toSaveError(e, "Duyệt thất bại, vui lòng thử lại"));
      // auto-rejected by the 30-day rule, or data changed: reload to show the new state
      if (e instanceof ApiError && ["PROPOSAL_AUTO_REJECTED", "PROPOSAL_ALREADY_REVIEWED", "VENUE_VERSION_CONFLICT"].includes(e.code)) onReload();
    }
  }, [authRequest, content, d.id, d.venue.dataVersion, edited, moveOn, onReload]);

  async function reject(e: React.FormEvent) {
    e.preventDefault();
    if (!note.trim()) return;
    setPending("reject");
    setError(null);
    try {
      await authRequest(`/admin/proposals/${d.id}/reject`, { method: "POST", body: { note } });
      toast.success("Đã từ chối đề xuất.");
      moveOn();
    } catch (err) {
      setPending(null);
      const se = toSaveError(err, "Từ chối thất bại");
      setError(se.fields.note ? { ...se, text: se.fields.note } : se);
    }
  }

  // A approve · R reject · J next · K previous (not while typing)
  useEffect(() => {
    function onKey(e: KeyboardEvent) {
      if (e.ctrlKey || e.metaKey || e.altKey || e.repeat) return;
      const t = e.target as HTMLElement | null;
      if (t && (t.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(t.tagName) || t.closest("[role=dialog],[role=listbox]"))) return;
      const k = e.key.toLowerCase();
      if (k === "j" && neighbors.next != null) router.push(`/admin/proposals/${neighbors.next}`);
      else if (k === "k" && neighbors.prev != null) router.push(`/admin/proposals/${neighbors.prev}`);
      else if (open && pending == null && k === "a" && !rejecting) void approve();
      else if (open && pending == null && k === "r") {
        e.preventDefault();
        setRejecting(true);
        setTimeout(() => noteRef.current?.focus(), 0);
      } else return;
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [approve, neighbors, open, pending, rejecting, router]);

  return (
    <AdminPage
      className="pb-0"
      back={{ href: "/admin/proposals", label: open ? "Đề xuất · Chờ duyệt" : "Đề xuất" }}
      title={
        <>
          {PROPOSAL_TYPE_LABEL[d.type]} · {d.venue.name}
          <Badge variant="outline" className="gap-2">
            <ConfidenceMeter value={d.confidence} className="[&>span:first-child]:w-8" />
            tin cậy
          </Badge>
          <StatusBadge status={proposalStatus(d.status)} />
        </>
      }
      description={
        <span className="flex flex-wrap items-center gap-x-3 gap-y-1">
          <span>
            {d.model} · {d.promptVersion}
          </span>
          <span className="tabular-nums">Tạo {formatDateTime(d.createdAt)}</span>
          {d.jobId != null && (
            <Link href="/admin/jobs" className="inline-flex items-center gap-1 hover:text-foreground">
              <ServerCog className="size-3.5" aria-hidden />
              tác vụ #{d.jobId}
            </Link>
          )}
          <Link href={`/venues/${d.venue.slug}`} target="_blank" className="inline-flex items-center gap-1 hover:text-foreground">
            Trang quán
            <ExternalLink className="size-3.5" aria-hidden />
          </Link>
        </span>
      }
      actions={
        <div className="flex gap-1">
          <Button
            variant="outline"
            size="icon-sm"
            disabled={neighbors.prev == null}
            onClick={() => neighbors.prev != null && router.push(`/admin/proposals/${neighbors.prev}`)}
            aria-label="Đề xuất trước (K)"
          >
            <ChevronLeft aria-hidden />
          </Button>
          <Button
            variant="outline"
            size="icon-sm"
            disabled={neighbors.next == null}
            onClick={() => neighbors.next != null && router.push(`/admin/proposals/${neighbors.next}`)}
            aria-label="Đề xuất tiếp (J)"
          >
            <ChevronRight aria-hidden />
          </Button>
        </div>
      }
    >
      {!open && (
        <Notice
          tone={d.status === "APPROVED" ? "success" : "danger"}
          title={`${proposalStatus(d.status).label} bởi ${d.reviewerEmail ?? "hệ thống"}`}
        >
          <span className="tabular-nums">{formatDateTime(d.reviewedAt)}</span>
          {d.reviewNote && ` · ${d.reviewNote}`}
        </Notice>
      )}
      {open && d.guard && <Notice tone="danger">{d.guard} Bấm duyệt sẽ tự động từ chối đề xuất này.</Notice>}
      {open && d.stale && (
        <Notice tone="warning">
          Dữ liệu quán đã thay đổi sau khi tạo đề xuất (phiên bản {d.baseVersion} → {d.venue.dataVersion}). Phần “hiện tại” là dữ liệu mới nhất, so
          sánh lại trước khi duyệt.
        </Notice>
      )}
      {open && d.problems.length > 0 && (
        <Notice tone="warning" title="Kiểm tra quy tắc phát hiện:">
          <ul className="list-disc pl-4">
            {d.problems.map((p, i) => (
              <li key={i}>{p}</li>
            ))}
          </ul>
        </Notice>
      )}

      <div className="flex flex-wrap items-start gap-5">
        <section className="w-full overflow-hidden rounded-lg border bg-card lg:w-[320px] lg:flex-none" aria-labelledby="source-heading">
          <h2 id="source-heading" className="border-b px-4 py-3 text-base font-semibold">
            Nguồn gốc
          </h2>
          <div className="p-4">
            <SourcePanel source={d.source} filePath={d.source ? `/admin/sources/${d.source.id}/file` : null} />
          </div>
        </section>
        <section className="min-w-0 flex-[1_1_520px] overflow-hidden rounded-lg border bg-card" aria-labelledby="proposal-heading">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b px-5 py-3">
            <div className="flex flex-col gap-0.5">
              <h2 id="proposal-heading" className="text-base font-semibold">
                {HEADING[d.type]}
              </h2>
              {open && (d.type === "PRICE_LIST" || d.type === "EVENT") && (
                <span className="text-xs text-muted-foreground">Dòng tô màu là chỗ khác bảng hiện tại. Sửa trực tiếp trước khi duyệt.</span>
              )}
            </div>
            {edited && <Badge variant="primary">Đã sửa</Badge>}
          </div>
          {d.type === "PRICE_LIST" && (
            <div className="p-5">
              <PriceDraftEditor
                draft={content as PriceDraft}
                current={(d.current as PriceDraft | null) ?? null}
                editable={open && pending == null}
                onChange={change}
              />
            </div>
          )}
          {d.type === "EVENT" && (
            <div className="p-5">
              <EventView
                draft={content as EventDraft}
                current={(d.current as { events: CurrentEvent[] } | null)?.events ?? []}
                editable={open && pending == null}
                onChange={change}
              />
            </div>
          )}
          {d.type === "ADDRESS" && <AddressView draft={content as AddressDraft} current={d.current as AddressCurrent} />}
          {d.type === "OPENING_HOURS" && (
            <HoursView
              draft={content as { hours: { weekday: number; open: string; close: string }[] | null; effectiveFrom: string | null }}
              current={(d.current as { hours: { weekday: number; open: string; close: string }[] } | null)?.hours ?? []}
              problems={d.problems}
            />
          )}
          {d.type === "MERGE" && (
            <MergeView draft={content as MergeDraft} current={d.current as { keep: VenueBrief | null; merge: VenueBrief | null }} />
          )}
        </section>
      </div>

      {open ? (
        <div className="sticky bottom-0 z-10 -mx-4 mt-auto flex flex-col gap-2.5 border-t bg-card/95 px-4 py-3 backdrop-blur md:-mx-8 md:px-8">
          {error && (
            <Notice tone="danger" title={error.text}>
              {error.problems.length > 0 && (
                <ul className="list-disc pl-4">
                  {error.problems.map((p, i) => (
                    <li key={i}>{p}</li>
                  ))}
                </ul>
              )}
            </Notice>
          )}
          {rejecting ? (
            <form onSubmit={reject}>
              <Field
                label={
                  <>
                    Lý do từ chối <span className="text-destructive-foreground">*</span>
                  </>
                }
                htmlFor="reject-note"
              >
                <div className="flex flex-wrap gap-2">
                  <Input
                    ref={noteRef}
                    id="reject-note"
                    value={note}
                    onChange={(e) => setNote(e.target.value)}
                    onKeyDown={(e) => e.key === "Escape" && setRejecting(false)}
                    maxLength={500}
                    placeholder="Ví dụ: ảnh là bảng giá cũ năm 2025"
                    className="min-w-64 flex-1"
                  />
                  <Button type="button" variant="ghost" onClick={() => setRejecting(false)}>
                    Hủy
                  </Button>
                  <Button type="submit" variant="destructive" loading={pending === "reject"} disabled={note.trim() === "" || pending != null}>
                    Xác nhận từ chối
                  </Button>
                </div>
              </Field>
            </form>
          ) : (
            <div className="flex flex-wrap items-center justify-end gap-2">
              <span className="mr-auto hidden text-[13px] text-muted-foreground md:inline">
                Phím tắt: <Kbd>A</Kbd> duyệt · <Kbd>R</Kbd> từ chối · <Kbd>J</Kbd>/<Kbd>K</Kbd> đề xuất tiếp
              </span>
              {edited && (
                <Button
                  variant="ghost"
                  onClick={() => {
                    setContent(d.content);
                    setEdited(false);
                  }}
                  disabled={pending != null}
                >
                  Bỏ thay đổi
                </Button>
              )}
              <Button variant="outline" className="text-red-700 hover:text-red-800" onClick={() => setRejecting(true)} disabled={pending != null}>
                Từ chối
              </Button>
              <Button onClick={() => void approve()} loading={pending === "approve"} disabled={pending != null}>
                <Check aria-hidden />
                {edited ? "Duyệt bản đã sửa" : "Duyệt"}
              </Button>
            </div>
          )}
        </div>
      ) : (
        <div className="pb-12" />
      )}
    </AdminPage>
  );
}

function Kbd({ children }: { children: React.ReactNode }) {
  return <kbd className="mx-0.5 rounded-sm border border-b-2 bg-card px-1.5 py-px font-sans text-[11px] font-medium text-foreground">{children}</kbd>;
}
