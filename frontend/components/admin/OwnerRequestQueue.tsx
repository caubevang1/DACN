"use client";

import { ExternalLink, FileText, Inbox } from "lucide-react";
import Link from "next/link";
import { useCallback, useEffect, useMemo, useState } from "react";
import { toast } from "sonner";
import { AdminPage } from "@/components/admin/AdminPage";
import { BulkBar, RowBox, SelectAllBox } from "@/components/admin/bulk/BulkBar";
import { BulkNoteDialog } from "@/components/admin/bulk/BulkNoteDialog";
import { BulkReportDialog } from "@/components/admin/bulk/BulkReportDialog";
import { useBulkAction } from "@/components/admin/bulk/useBulkAction";
import { useSelection } from "@/components/admin/bulk/useSelection";
import { adminSummaryChanged } from "@/components/admin/useAdminSummary";
import { ConfirmDialog } from "@/components/common/ConfirmDialog";
import { Count } from "@/components/common/Count";
import { EmptyState } from "@/components/common/EmptyState";
import { Field } from "@/components/common/Field";
import { SkeletonRows } from "@/components/common/Loading";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { Textarea } from "@/components/ui/textarea";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { CLAIM_ROLE_LABEL, REMOVAL_SCOPE_LABEL, REQUEST_STATUS_LABEL, type RequestPage, type RequestRow } from "@/lib/types/owner";
import { formatDate, formatDateTime } from "@/lib/types/pipeline";
import { requestStatus } from "@/lib/ui/status";
import { cn } from "@/lib/utils";

type Kind = "claim" | "removal";

const FILTERS = {
  claim: ["PENDING", "APPROVED", "REJECTED", "ALL"],
  removal: ["PENDING", "DONE", "REJECTED", "ALL"],
} as const;
const BASE = { claim: "/admin/claims", removal: "/admin/removals" };
const TITLE = { claim: "Yêu cầu nhận quán", removal: "Yêu cầu gỡ thông tin" };

/** What resolving a removal request does, by its scope. */
const RESOLVE_LABEL: Record<string, string> = {
  VENUE: "Ẩn quán",
  PRICE_LIST: "Gỡ bảng giá",
  EVENTS: "Gỡ sự kiện",
  OTHER: "Đánh dấu đã xử lý",
};

/** What approving removal requests of a scope does to {@code n} venues. */
const RESOLVE_EFFECT: Record<string, (n: number) => string> = {
  VENUE: (n) => `ẩn ${n} quán`,
  PRICE_LIST: (n) => `gỡ bảng giá của ${n} quán`,
  EVENTS: (n) => `gỡ sự kiện của ${n} quán`,
  OTHER: (n) => `đánh dấu đã xử lý ${n} yêu cầu`,
};

/** What approving the ticked removal requests does, by scope. */
function removalEffects(rows: RequestRow[]): string {
  const counts = new Map<string, number>();
  for (const r of rows) {
    const scope = r.scope && RESOLVE_EFFECT[r.scope] ? r.scope : "OTHER";
    counts.set(scope, (counts.get(scope) ?? 0) + 1);
  }
  const parts = [...counts].map(([scope, n]) => RESOLVE_EFFECT[scope](n));
  return `Sẽ ${parts.join(", ")}. Người gửi được báo kết quả.`;
}

/**
 * Admin queue of claims ({@code kind="claim"}) or removal requests ({@code "removal"}): list on the left, the chosen
 * request on the right; pending requests can be ticked and approved or rejected together.
 */
export default function OwnerRequestQueue({ kind }: { kind: Kind }) {
  const { authRequest } = useAuth();
  const [status, setStatus] = useState<string>("PENDING");
  const [page, setPage] = useState<{ status: string; data: RequestPage } | null>(null);
  const [selected, setSelected] = useState<number | null>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    authRequest<RequestPage>(`${BASE[kind]}?status=${status}`)
      .then((data) => !cancelled && setPage({ status, data }))
      .catch(() => !cancelled && setPage({ status, data: { items: [], pending: 0 } }));
    return () => {
      cancelled = true;
    };
  }, [authRequest, kind, status, reload]);

  const data = page?.status === status ? page.data : null;
  const current = data?.items.find((r) => r.id === selected) ?? data?.items[0] ?? null;
  const pendingTab = status === "PENDING";
  const ids = useMemo(() => (pendingTab ? (data?.items.filter((r) => r.status === "PENDING").map((r) => r.id) ?? []) : []), [pendingTab, data]);
  const names = useMemo(() => new Map(data?.items.map((r) => [r.id, `${r.venueName} · ${r.userEmail}`]) ?? []), [data]);
  const selection = useSelection(ids);
  const { clear } = selection;
  const bulk = useBulkAction(
    useCallback(() => {
      clear();
      setSelected(null);
      setReload((n) => n + 1);
      adminSummaryChanged();
    }, [clear]),
  );
  const [asking, setAsking] = useState<"approve" | "reject" | null>(null);
  const picked = data?.items.filter((r) => selection.has(r.id)) ?? [];
  const count = picked.length;

  async function approveSelected() {
    const ok =
      kind === "claim"
        ? await bulk.run(
            "approve",
            `${BASE.claim}/bulk-approve`,
            { ids: selection.selected },
            { done: (n) => `Đã duyệt ${n} yêu cầu nhận quán.`, names },
          )
        : await bulk.run(
            "approve",
            `${BASE.removal}/bulk-resolve`,
            { ids: selection.selected, action: "DONE" },
            { done: (n) => `Đã xử lý ${n} yêu cầu gỡ.`, names },
          );
    if (ok) setAsking(null);
  }

  async function rejectSelected(note: string) {
    const ok =
      kind === "claim"
        ? await bulk.run("reject", `${BASE.claim}/bulk-reject`, { ids: selection.selected, note }, { done: (n) => `Đã từ chối ${n} yêu cầu.`, names })
        : await bulk.run(
            "reject",
            `${BASE.removal}/bulk-resolve`,
            { ids: selection.selected, action: "REJECTED", note },
            { done: (n) => `Đã từ chối ${n} yêu cầu.`, names },
          );
    if (ok) setAsking(null);
  }

  async function act(path: string, body: unknown, done: string): Promise<boolean> {
    try {
      await authRequest(path, { method: "POST", body });
      toast.success(done);
      setSelected(null);
      setReload((r) => r + 1);
      adminSummaryChanged();
      return true;
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Thao tác thất bại");
      return false;
    }
  }

  return (
    <AdminPage
      title={TITLE[kind]}
      actions={
        <Tabs value={status} onValueChange={setStatus}>
          <TabsList>
            {FILTERS[kind].map((s) => (
              <TabsTrigger key={s} value={s}>
                {s === "ALL" ? "Tất cả" : REQUEST_STATUS_LABEL[s]}
                {s === "PENDING" && <Count value={page?.data.pending ?? 0} />}
              </TabsTrigger>
            ))}
          </TabsList>
        </Tabs>
      }
    >
      {data === null ? (
        <SkeletonRows rows={3} />
      ) : data.items.length === 0 ? (
        <EmptyState icon={Inbox} title="Không có yêu cầu nào." className="rounded-lg border bg-card" />
      ) : (
        <div className="flex flex-wrap items-start gap-5">
          <section className="w-full overflow-hidden rounded-lg border bg-card lg:w-[320px] lg:flex-none" aria-labelledby="queue-heading">
            <div className="flex items-center justify-between border-b px-3.5 py-3">
              <span className="flex items-center gap-2.5">
                {ids.length > 0 && <SelectAllBox selection={selection} label="Chọn mọi yêu cầu đang chờ" />}
                <h2 id="queue-heading" className="text-sm font-semibold">
                  Hàng chờ
                </h2>
              </span>
              <span className="text-xs text-muted-foreground">Cũ nhất trước</span>
            </div>
            <ul>
              {data.items.map((r) => (
                <li key={r.id} className="flex items-stretch border-b border-b-zinc-100">
                  {ids.includes(r.id) && (
                    <span className="flex items-start py-3.5 pl-3.5">
                      <RowBox selection={selection} id={r.id} label={`Chọn yêu cầu của ${r.userName} cho ${r.venueName}`} />
                    </span>
                  )}
                  <button
                    type="button"
                    onClick={() => setSelected(r.id)}
                    aria-current={current?.id === r.id ? "true" : undefined}
                    className={cn(
                      "flex min-w-0 flex-1 cursor-pointer flex-col gap-1 border-l-2 border-l-transparent px-3.5 py-3 text-left hover:bg-muted/60",
                      current?.id === r.id && "border-l-primary bg-accent/60 hover:bg-accent/60",
                    )}
                  >
                    <span className="flex items-center justify-between gap-2">
                      <b className="truncate text-sm font-medium">{r.venueName}</b>
                      {status === "ALL" || r.status !== "PENDING" ? (
                        <StatusBadge status={requestStatus(r.status)} />
                      ) : kind === "removal" && r.scope ? (
                        <Badge variant="danger">{RESOLVE_LABEL[r.scope]}</Badge>
                      ) : null}
                    </span>
                    <span className="truncate text-xs text-muted-foreground tabular-nums">
                      {r.userName} · {formatDate(r.createdAt)}
                      {r.evidenceCount > 0 ? ` · ${r.evidenceCount} tệp minh chứng` : ""}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          </section>
          {current && <RequestDetail key={current.id} kind={kind} row={current} onAct={act} />}
        </div>
      )}

      <BulkBar selection={selection} noun="yêu cầu">
        <Button
          variant="outline"
          size="sm"
          className="text-red-700 hover:text-red-800"
          onClick={() => setAsking("reject")}
          disabled={bulk.pending != null}
        >
          Từ chối
        </Button>
        <Button size="sm" onClick={() => setAsking("approve")} disabled={bulk.pending != null}>
          {kind === "claim" ? `Duyệt ${count} yêu cầu` : `Xử lý ${count} yêu cầu`}
        </Button>
      </BulkBar>

      <ConfirmDialog
        open={asking === "approve"}
        onOpenChange={(o) => setAsking(o ? "approve" : null)}
        title={kind === "claim" ? `Duyệt ${count} yêu cầu nhận quán?` : `Xử lý ${count} yêu cầu gỡ?`}
        description={
          kind === "claim"
            ? "Mỗi quán được giao cho người gửi yêu cầu. Nếu nhiều yêu cầu cùng một quán, yêu cầu đầu danh sách được duyệt, các yêu cầu còn lại tự bị từ chối. Quán đã có chủ được bỏ qua."
            : removalEffects(picked)
        }
        confirmLabel={kind === "claim" ? "Duyệt" : "Xử lý"}
        destructive={kind === "removal" && picked.some((r) => r.scope === "VENUE")}
        pending={bulk.pending === "approve"}
        onConfirm={() => void approveSelected()}
      />
      <BulkNoteDialog
        key={reload}
        open={asking === "reject"}
        onOpenChange={(o) => setAsking(o ? "reject" : null)}
        title={`Từ chối ${count} yêu cầu?`}
        description="Cùng một lý do được gửi cho từng người yêu cầu."
        confirmLabel="Từ chối"
        pending={bulk.pending === "reject"}
        onConfirm={(note) => void rejectSelected(note)}
      />
      <BulkReportDialog report={bulk.report} onClose={bulk.closeReport} />
    </AdminPage>
  );
}

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="flex justify-between gap-4 border-b border-zinc-100 py-[9px] text-sm last:border-0">
      <span className="shrink-0 text-muted-foreground">{label}</span>
      <span className="text-right">{children}</span>
    </div>
  );
}

function RequestDetail({
  kind,
  row,
  onAct,
}: {
  kind: Kind;
  row: RequestRow;
  onAct: (path: string, body: unknown, done: string) => Promise<boolean>;
}) {
  const { authBlob } = useAuth();
  const [note, setNote] = useState("");
  const [pending, setPending] = useState<"approve" | "reject" | null>(null);
  const [confirmHide, setConfirmHide] = useState(false);
  const [noteError, setNoteError] = useState<string | null>(null);
  const path = `${BASE[kind]}/${row.id}`;
  const open = row.status === "PENDING";
  const resolveLabel = row.scope ? RESOLVE_LABEL[row.scope] : "Đánh dấu đã xử lý";

  async function openEvidence(n: number) {
    // open the tab synchronously so popup blockers allow it, then point it at the blob
    const tab = window.open("", "_blank");
    try {
      const blob = await authBlob(`${path}/evidence/${n}`);
      const url = URL.createObjectURL(blob);
      if (tab) tab.location.href = url;
      setTimeout(() => URL.revokeObjectURL(url), 60_000);
    } catch {
      tab?.close();
      toast.error("Không mở được tệp minh chứng");
    }
  }

  async function run(which: "approve" | "reject", p: string, body: unknown, done: string) {
    setPending(which);
    await onAct(p, body, done);
    setPending(null);
  }

  function reject() {
    if (!note.trim()) {
      setNoteError("Nhập lý do trước khi từ chối");
      return;
    }
    if (kind === "claim") void run("reject", `${path}/reject`, { note }, "Đã từ chối yêu cầu.");
    else void run("reject", `${path}/resolve`, { action: "REJECTED", note }, "Đã từ chối yêu cầu.");
  }

  function approve() {
    if (kind === "claim") void run("approve", `${path}/approve`, undefined, `Đã giao ${row.venueName} cho ${row.userEmail}.`);
    else if (row.scope === "VENUE") setConfirmHide(true);
    else void run("approve", `${path}/resolve`, { action: "DONE", note: note || null }, "Đã xử lý yêu cầu.");
  }

  return (
    <section className="min-w-0 flex-[1_1_520px] overflow-hidden rounded-lg border bg-card" aria-labelledby="request-heading">
      <div className="flex flex-wrap items-start justify-between gap-3 border-b px-5 py-4">
        <div className="flex min-w-0 flex-col gap-0.5">
          <h2 id="request-heading" className="text-base font-semibold">
            {kind === "claim" ? "Yêu cầu nhận quán" : "Yêu cầu gỡ"} ·{" "}
            <Link href={`/venues/${row.venueSlug}`} target="_blank" className="inline-flex items-center gap-1 hover:text-primary">
              {row.venueName}
              <ExternalLink className="size-3.5" aria-hidden />
            </Link>
          </h2>
          <span className="text-xs text-muted-foreground tabular-nums">Gửi {formatDateTime(row.createdAt)}</span>
        </div>
        <StatusBadge status={requestStatus(row.status)} />
      </div>
      <div className="flex flex-col gap-3.5 px-5 py-4">
        {kind === "claim" && row.currentOwnerEmail && (
          <Notice tone="warning">Quán đang có chủ: {row.currentOwnerEmail}. Duyệt sẽ chuyển quyền quản lý.</Notice>
        )}
        {row.venueStatus !== "ACTIVE" && <Notice tone="info">Quán đang ở trạng thái {row.venueStatus}.</Notice>}
        <div>
          <Row label="Người gửi">
            {row.userName} · {row.userEmail}
            {row.userPhone && <span className="tabular-nums"> · {row.userPhone}</span>}
            {kind === "claim" && row.userVenues > 0 && <span className="text-muted-foreground"> · đã quản lý {row.userVenues} quán</span>}
            {row.requesterIsOwner && (
              <Badge variant="success" className="ml-1.5">
                Chủ quán này
              </Badge>
            )}
          </Row>
          {row.role && <Row label="Vai trò">{CLAIM_ROLE_LABEL[row.role]}</Row>}
          {row.scope && <Row label="Cần gỡ">{REMOVAL_SCOPE_LABEL[row.scope]}</Row>}
          {row.message && (
            <Row label={kind === "claim" ? "Lời nhắn" : "Lý do"}>
              <span className="whitespace-pre-wrap">{row.message}</span>
            </Row>
          )}
        </div>
        <div className="flex flex-col gap-2">
          <span className="text-[13px] font-medium">Minh chứng</span>
          {row.evidenceCount > 0 ? (
            <div className="flex flex-wrap gap-2">
              {Array.from({ length: row.evidenceCount }, (_, n) => (
                <Button key={n} variant="outline" onClick={() => void openEvidence(n)}>
                  <FileText aria-hidden />
                  {row.evidenceCount > 1 ? `Tệp ${n + 1}` : "Mở tệp minh chứng"}
                  <ExternalLink className="text-muted-foreground" aria-hidden />
                </Button>
              ))}
            </div>
          ) : (
            <span className="text-[13px] text-muted-foreground">
              {row.requesterIsOwner ? "Không cần (người gửi là chủ quán)." : "Không kèm minh chứng."}
            </span>
          )}
        </div>
        {open ? (
          <Field
            label={
              <>
                Ghi chú <span className="font-normal text-muted-foreground">(bắt buộc khi từ chối)</span>
              </>
            }
            htmlFor={`note-${row.id}`}
            error={noteError}
          >
            <Textarea
              id={`note-${row.id}`}
              rows={2}
              value={note}
              onChange={(e) => {
                setNote(e.target.value);
                setNoteError(null);
              }}
              maxLength={1000}
              placeholder="Gửi kèm cho người yêu cầu"
              disabled={pending != null}
              aria-invalid={noteError ? true : undefined}
            />
          </Field>
        ) : (
          row.reviewNote && (
            <Notice tone="info" title="Ghi chú khi xử lý">
              {row.reviewNote}
              {row.reviewerEmail && ` · ${row.reviewerEmail}`}
            </Notice>
          )
        )}
      </div>
      {open && (
        <div className="flex flex-wrap items-center justify-end gap-2 border-t bg-background px-5 py-3">
          <Button
            variant="outline"
            className="text-red-700 hover:text-red-800"
            onClick={reject}
            loading={pending === "reject"}
            disabled={pending != null}
          >
            Từ chối
          </Button>
          <Button onClick={approve} loading={pending === "approve"} disabled={pending != null}>
            {kind === "claim" ? "Duyệt" : resolveLabel}
          </Button>
        </div>
      )}
      <ConfirmDialog
        open={confirmHide}
        onOpenChange={setConfirmHide}
        title={`Ẩn quán ${row.venueName}?`}
        description="Quán sẽ không còn xuất hiện trên trang công khai. Có thể hiện lại trong trang sửa quán."
        confirmLabel="Ẩn quán"
        destructive
        pending={pending === "approve"}
        onConfirm={() => {
          setConfirmHide(false);
          void run("approve", `${path}/resolve`, { action: "DONE", note: note || null }, "Đã ẩn quán và xử lý yêu cầu.");
        }}
      />
    </section>
  );
}
