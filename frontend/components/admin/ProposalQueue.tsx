"use client";

import { CheckCheck, CircleCheckBig, TriangleAlert, X } from "lucide-react";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { AdminPage } from "@/components/admin/AdminPage";
import { BulkBar, RowBox, SelectAllBox } from "@/components/admin/bulk/BulkBar";
import { BulkNoteDialog } from "@/components/admin/bulk/BulkNoteDialog";
import { BulkReportDialog } from "@/components/admin/bulk/BulkReportDialog";
import { useBulkAction } from "@/components/admin/bulk/useBulkAction";
import { useSelection } from "@/components/admin/bulk/useSelection";
import { adminSummaryChanged } from "@/components/admin/useAdminSummary";
import { ConfidenceRing } from "@/components/common/ConfidenceMeter";
import { ConfirmDialog } from "@/components/common/ConfirmDialog";
import { Count } from "@/components/common/Count";
import { EmptyState } from "@/components/common/EmptyState";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { PROPOSAL_TYPE_LABEL, type ProposalPage, type ProposalStatus, type ProposalType } from "@/lib/types/pipeline";
import { proposalStatus } from "@/lib/ui/status";
import { relativeTime } from "@/lib/ui/time";
import { cn } from "@/lib/utils";

type Tab = ProposalStatus | "ALL";
type Sort = "confidence" | "newest";

const STATUS_TABS: { value: Tab; label: string }[] = [
  { value: "PENDING", label: "Chờ duyệt" },
  { value: "APPROVED", label: "Đã duyệt" },
  { value: "REJECTED", label: "Đã từ chối" },
  { value: "ALL", label: "Tất cả" },
];

const TYPES = Object.keys(PROPOSAL_TYPE_LABEL) as ProposalType[];
const ALL_TYPES = "__all";
/** Most proposals one "approve all" call takes (matches the server). */
const APPROVE_ALL_LIMIT = 500;
const HELD_BACK =
  "Đề xuất gộp quán, có cảnh báo, bảng giá có lỗi, vị trí gần đúng hoặc khác phường, dữ liệu quán đã đổi, hay vướng quy tắc 30 ngày được giữ lại để duyệt từng cái.";

/** Proposal queue: highest confidence (or newest) first, filter by type and status; tick rows to approve or reject them together. */
export default function ProposalQueue() {
  const { authRequest } = useAuth();
  const router = useRouter();
  const [status, setStatus] = useState<Tab>("PENDING");
  const [type, setType] = useState<string>(ALL_TYPES);
  const [sort, setSort] = useState<Sort>("confidence");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<{ key: string; page?: ProposalPage; error?: string; at?: number } | null>(null);
  const [reload, setReload] = useState(0);
  const [asking, setAsking] = useState<"all" | "reject" | null>(null);
  const key = `${status}|${type}|${sort}|${page}|${reload}`;

  useEffect(() => {
    let cancelled = false;
    const qs = new URLSearchParams({ status, sort, page: String(page), size: "30" });
    if (type !== ALL_TYPES) qs.set("type", type);
    authRequest<ProposalPage>(`/admin/proposals?${qs}`)
      .then((p) => !cancelled && setData({ key, page: p, at: Date.now() }))
      .catch((e: unknown) => !cancelled && setData({ key, error: e instanceof ApiError ? e.message : "Không tải được" }));
    return () => {
      cancelled = true;
    };
  }, [authRequest, key, page, sort, status, type]);

  const current = data?.key === key ? data : null;
  const shown = current?.page ?? data?.page;
  const pendingByType = shown?.pending ?? {};
  const pendingTotal = Object.values(pendingByType).reduce((n, v) => n + v, 0);
  const totalPages = current?.page ? Math.ceil(current.page.total / current.page.size) : 0;
  const now = data?.at ?? 0;
  const pendingTab = status === "PENDING";
  const ids = useMemo(() => (pendingTab ? (current?.page?.items.map((p) => p.id) ?? []) : []), [pendingTab, current]);
  const names = useMemo(() => new Map(shown?.items.map((p) => [p.id, p.venueName]) ?? []), [shown]);
  const selection = useSelection(ids);
  const { clear } = selection;
  const refresh = useCallback(() => {
    clear();
    setReload((n) => n + 1);
    adminSummaryChanged();
  }, [clear]);
  const bulk = useBulkAction(refresh);
  const waiting = pendingTab ? (current?.page?.total ?? 0) : 0;
  const typeLabel = type === ALL_TYPES ? "" : ` loại ${PROPOSAL_TYPE_LABEL[type as ProposalType].toLowerCase()}`;

  async function approveSelected() {
    await bulk.run("approve", "/admin/proposals/bulk-approve", { ids: selection.selected }, { done: (n) => `Đã duyệt ${n} đề xuất.`, names });
  }

  async function rejectSelected(note: string) {
    if (
      await bulk.run("reject", "/admin/proposals/bulk-reject", { ids: selection.selected, note }, { done: (n) => `Đã từ chối ${n} đề xuất.`, names })
    )
      setAsking(null);
  }

  async function approveAll() {
    const qs = type === ALL_TYPES ? "" : `?type=${type}`;
    if (await bulk.run("all", `/admin/proposals/approve-all${qs}`, undefined, { done: (n) => `Đã duyệt ${n} đề xuất.` })) setAsking(null);
  }

  function reset<T>(set: (v: T) => void) {
    return (v: T) => {
      set(v);
      setPage(0);
    };
  }

  return (
    <AdminPage
      title="Đề xuất"
      description="Thay đổi do AI đọc từ fanpage và nguồn. Duyệt trước khi hiện cho khách."
      actions={
        waiting > 0 && (
          <Button size="sm" onClick={() => setAsking("all")} disabled={bulk.pending != null}>
            <CheckCheck aria-hidden />
            Duyệt tất cả ({waiting})
          </Button>
        )
      }
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Tabs value={status} onValueChange={(v) => reset(setStatus)(v as Tab)}>
          <TabsList>
            {STATUS_TABS.map((t) => (
              <TabsTrigger key={t.value} value={t.value}>
                {t.label}
                {t.value === "PENDING" && <Count value={pendingTotal} />}
              </TabsTrigger>
            ))}
          </TabsList>
        </Tabs>
        <div className="flex flex-wrap gap-2">
          <Select value={type} onValueChange={reset(setType)}>
            <SelectTrigger size="sm" className="h-9 w-52" aria-label="Loại đề xuất">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL_TYPES}>Loại đề xuất: Tất cả</SelectItem>
              {TYPES.map((t) => (
                <SelectItem key={t} value={t}>
                  {PROPOSAL_TYPE_LABEL[t]}
                  {pendingByType[t] ? ` (${pendingByType[t]} chờ)` : ""}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <Select value={sort} onValueChange={(v) => reset(setSort)(v as Sort)}>
            <SelectTrigger size="sm" className="h-9 w-60" aria-label="Sắp xếp">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="confidence">Sắp xếp: Tin cậy cao trước</SelectItem>
              <SelectItem value="newest">Sắp xếp: Mới nhất</SelectItem>
            </SelectContent>
          </Select>
        </div>
      </div>

      {current?.error && <Notice tone="danger">{current.error}</Notice>}

      <div className="flex flex-col gap-3">
        {pendingTab && shown && shown.items.length > 0 && (
          <div className="flex items-center gap-3 px-1">
            <SelectAllBox selection={selection} label="Chọn mọi đề xuất trên trang" />
            <span className="text-sm text-text-secondary">Chọn tất cả trên trang</span>
          </div>
        )}
        <ul className={cn("flex flex-col gap-3 transition-opacity", !current && shown && "opacity-60")}>
          {!shown &&
            !current?.error &&
            Array.from({ length: 5 }, (_, i) => (
              <li key={i}>
                <Skeleton className="h-[88px] w-full rounded-card" />
              </li>
            ))}
          {shown?.items.map((p) => (
            <li
              key={p.id}
              onClick={() => router.push(`/admin/proposals/${p.id}`)}
              data-state={selection.has(p.id) ? "selected" : undefined}
              className="flex cursor-pointer items-center gap-4 rounded-card border border-border-soft px-5 py-4 transition-colors hover:border-foreground data-[state=selected]:border-foreground data-[state=selected]:bg-muted/50"
            >
              {pendingTab && (
                <span onClick={(e) => e.stopPropagation()}>
                  <RowBox selection={selection} id={p.id} label={`Chọn đề xuất ${p.venueName}`} />
                </span>
              )}
              <ConfidenceRing value={p.confidence} />
              <div className="flex min-w-0 flex-1 flex-col gap-1">
                <div className="flex flex-wrap items-center gap-2">
                  <Badge variant="outline">{PROPOSAL_TYPE_LABEL[p.type]}</Badge>
                  <b className="font-semibold">{p.venueName}</b>
                  {p.status !== "PENDING" && <StatusBadge status={proposalStatus(p.status)} />}
                  {p.warnings > 0 && (
                    <Badge variant="warning">
                      <TriangleAlert aria-hidden />
                      {p.warnings} cảnh báo
                    </Badge>
                  )}
                </div>
                {/* the card is clickable; this link is the keyboard and screen-reader path */}
                <a
                  href={`/admin/proposals/${p.id}`}
                  onClick={(e) => e.stopPropagation()}
                  className="line-clamp-2 text-text-secondary hover:text-foreground hover:underline"
                >
                  {p.summary ?? `${PROPOSAL_TYPE_LABEL[p.type]} #${p.id}`}
                </a>
              </div>
              <span className="shrink-0 text-sm text-text-secondary tabular-nums">{now ? relativeTime(p.createdAt, now) : ""}</span>
            </li>
          ))}
        </ul>
        {current?.page && current.page.items.length === 0 && (
          <EmptyState icon={CircleCheckBig} title={status === "PENDING" ? "Không còn đề xuất nào chờ duyệt." : "Không có đề xuất nào."} />
        )}
        <div className="flex flex-wrap items-center justify-between gap-3 px-1">
          <span className="text-sm text-text-secondary">
            Vòng tròn là độ tin cậy: <span className="text-emerald-700">≥ 85% cao</span> · <span className="text-amber-800">60–84% cần xem</span> ·{" "}
            <span className="text-red-700">&lt; 60% thấp</span>
          </span>
          {totalPages > 1 && (
            <nav className="flex items-center gap-2" aria-label="Phân trang">
              <Button variant="outline" size="sm" disabled={page === 0} onClick={() => setPage(page - 1)}>
                Trước
              </Button>
              <span className="px-2 text-[13px] tabular-nums">
                Trang <b>{page + 1}</b>/{totalPages}
              </span>
              <Button variant="outline" size="sm" disabled={page + 1 >= totalPages} onClick={() => setPage(page + 1)}>
                Sau
              </Button>
            </nav>
          )}
        </div>
      </div>

      <BulkBar selection={selection} noun="đề xuất">
        <Button
          variant="outline"
          size="sm"
          className="text-red-700 hover:text-red-800"
          onClick={() => setAsking("reject")}
          disabled={bulk.pending != null}
        >
          <X aria-hidden />
          Từ chối
        </Button>
        <Button size="sm" onClick={() => void approveSelected()} loading={bulk.pending === "approve"} disabled={bulk.pending != null}>
          <CheckCheck aria-hidden />
          Duyệt {selection.selected.length} đề xuất
        </Button>
      </BulkBar>

      <ConfirmDialog
        open={asking === "all"}
        onOpenChange={(o) => setAsking(o ? "all" : null)}
        title={`Duyệt ${Math.min(waiting, APPROVE_ALL_LIMIT)} đề xuất${typeLabel} đang chờ?`}
        description={
          HELD_BACK + (waiting > APPROVE_ALL_LIMIT ? ` Mỗi lần duyệt tối đa ${APPROVE_ALL_LIMIT} đề xuất; bấm lại để duyệt phần còn lại.` : "")
        }
        confirmLabel="Duyệt tất cả"
        pending={bulk.pending === "all"}
        onConfirm={() => void approveAll()}
      />
      <BulkNoteDialog
        key={reload}
        open={asking === "reject"}
        onOpenChange={(o) => setAsking(o ? "reject" : null)}
        title={`Từ chối ${selection.selected.length} đề xuất?`}
        description="Cùng một lý do được ghi cho mọi đề xuất đã chọn."
        confirmLabel="Từ chối"
        pending={bulk.pending === "reject"}
        onConfirm={(note) => void rejectSelected(note)}
      />
      <BulkReportDialog report={bulk.report} onClose={bulk.closeReport} />
    </AdminPage>
  );
}
