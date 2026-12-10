"use client";

import { CircleCheckBig, RefreshCw, RotateCcw } from "lucide-react";
import { useCallback, useEffect, useMemo, useState } from "react";
import { toast } from "sonner";
import { AdminPage } from "@/components/admin/AdminPage";
import { BulkBar, RowBox, SelectAllBox } from "@/components/admin/bulk/BulkBar";
import { BulkReportDialog } from "@/components/admin/bulk/BulkReportDialog";
import { useBulkAction } from "@/components/admin/bulk/useBulkAction";
import { useSelection } from "@/components/admin/bulk/useSelection";
import { adminSummaryChanged } from "@/components/admin/useAdminSummary";
import { Count } from "@/components/common/Count";
import { EmptyState } from "@/components/common/EmptyState";
import { StatusBadge } from "@/components/common/StatusBadge";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { formatDateTime, formatTime, JOB_TYPE_LABEL, type JobPage, type JobStatus } from "@/lib/types/pipeline";
import { jobStatus } from "@/lib/ui/status";
import { cn } from "@/lib/utils";

type Tab = JobStatus | "OPEN";

const TABS: { value: Tab; label: string; count: (c: JobPage["counts"]) => number | null; tone?: "danger" | "muted" }[] = [
  { value: "FAILED", label: "Lỗi", count: (c) => c.failed, tone: "danger" },
  { value: "OPEN", label: "Đang chờ, đang chạy", count: (c) => c.pending + c.running, tone: "muted" },
  { value: "DONE", label: "Xong", count: () => null },
];

/** Background jobs: last error, retry one, the ticked ones or every failed job. */
export default function JobList() {
  const { authRequest } = useAuth();
  const [tab, setTab] = useState<Tab>("FAILED");
  const [data, setData] = useState<{ tab: Tab; page: JobPage } | null>(null);
  const [reload, setReload] = useState(0);
  const [busy, setBusy] = useState<number | "all" | null>(null);

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<JobPage>(`/admin/jobs?status=${tab}&limit=100`)
        .then((page) => !cancelled && setData({ tab, page }))
        .catch(() => {});
    void load();
    const timer = tab === "OPEN" ? setInterval(load, 3000) : undefined;
    return () => {
      cancelled = true;
      if (timer) clearInterval(timer);
    };
  }, [authRequest, tab, reload]);

  const page = data?.tab === tab ? data.page : null;
  const counts = data?.page.counts;
  const failedTab = tab === "FAILED";
  const cols = failedTab ? 6 : 5;
  const ids = useMemo(() => (failedTab ? (page?.items.filter((j) => j.status === "FAILED").map((j) => j.id) ?? []) : []), [failedTab, page]);
  const selection = useSelection(ids);
  const names = useMemo(() => new Map(page?.items.map((j) => [j.id, `${JOB_TYPE_LABEL[j.type] ?? j.type} #${j.id}`]) ?? []), [page]);
  const { clear } = selection;
  const refresh = useCallback(() => {
    clear();
    setReload((n) => n + 1);
    adminSummaryChanged();
  }, [clear]);
  const bulk = useBulkAction(refresh);

  async function retry(id: number) {
    setBusy(id);
    try {
      await authRequest(`/admin/jobs/${id}/retry`, { method: "POST" });
      toast.success(`Đã xếp lịch chạy lại tác vụ #${id}.`);
      setReload((r) => r + 1);
      adminSummaryChanged();
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Không chạy lại được");
    } finally {
      setBusy(null);
    }
  }

  async function retryAll() {
    setBusy("all");
    try {
      const r = await authRequest<{ retried: number }>("/admin/jobs/retry-failed", { method: "POST" });
      toast.success(r.retried > 0 ? `Đã xếp lịch chạy lại ${r.retried} tác vụ.` : "Không còn tác vụ lỗi nào.");
      setReload((n) => n + 1);
      adminSummaryChanged();
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Không chạy lại được");
    } finally {
      setBusy(null);
    }
  }

  return (
    <AdminPage
      title="Tác vụ"
      description="Thu thập fanpage, đọc ảnh, chuẩn hóa địa chỉ, gửi thông báo."
      actions={
        <Button variant="outline" size="sm" onClick={() => void retryAll()} loading={busy === "all"} disabled={busy != null || !counts?.failed}>
          <RotateCcw aria-hidden />
          Chạy lại tất cả lỗi
        </Button>
      }
    >
      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <JobStat label="Lỗi" value={counts?.failed} danger={(counts?.failed ?? 0) > 0} />
        <JobStat label="Đang chạy" value={counts?.running} />
        <JobStat label="Đang chờ" value={counts?.pending} />
        <JobStat label="Xong 24 giờ qua" value={counts?.doneLast24h} />
      </div>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Tabs value={tab} onValueChange={(v) => setTab(v as Tab)}>
          <TabsList>
            {TABS.map((t) => {
              const n = counts ? t.count(counts) : null;
              return (
                <TabsTrigger key={t.value} value={t.value}>
                  {t.label}
                  {n != null && <Count value={n} muted={t.tone === "muted"} className={t.tone === "danger" ? "bg-red-600 text-white" : undefined} />}
                </TabsTrigger>
              );
            })}
          </TabsList>
        </Tabs>
        <Button variant="ghost" size="sm" onClick={() => setReload((r) => r + 1)}>
          <RefreshCw aria-hidden />
          Làm mới
        </Button>
      </div>

      <div className="overflow-hidden rounded-lg border bg-card">
        <div className="overflow-x-auto">
          <Table className="min-w-[820px]">
            <TableHeader>
              <TableRow>
                {failedTab && (
                  <TableHead className="w-10">
                    <SelectAllBox selection={selection} label="Chọn mọi tác vụ lỗi" />
                  </TableHead>
                )}
                <TableHead className="w-[24%]">Tác vụ</TableHead>
                <TableHead className="w-[20%]">Quán</TableHead>
                <TableHead className="w-[16%]">Trạng thái</TableHead>
                <TableHead className="w-[30%]">Lỗi cuối</TableHead>
                <TableHead className="w-[10%]">
                  <span className="sr-only">Thao tác</span>
                </TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {!page &&
                Array.from({ length: 4 }, (_, i) => (
                  <TableRow key={i}>
                    <TableCell colSpan={cols}>
                      <Skeleton className="h-8 w-full" />
                    </TableCell>
                  </TableRow>
                ))}
              {page?.items.map((j) => (
                <TableRow key={j.id} className="align-top" data-state={selection.has(j.id) ? "selected" : undefined}>
                  {failedTab && (
                    <TableCell>{j.status === "FAILED" && <RowBox selection={selection} id={j.id} label={`Chọn tác vụ #${j.id}`} />}</TableCell>
                  )}
                  <TableCell>
                    <div className="flex flex-col gap-0.5">
                      <span className="font-medium">{JOB_TYPE_LABEL[j.type] ?? j.type}</span>
                      <span className="font-mono text-xs text-muted-foreground">
                        #{j.id} · {formatDateTime(j.createdAt)}
                      </span>
                    </div>
                  </TableCell>
                  <TableCell>{j.venueName ?? <span className="text-muted-foreground">—</span>}</TableCell>
                  <TableCell>
                    <div className="flex flex-col items-start gap-1">
                      <StatusBadge status={jobStatus(j.status, j.attempts)} />
                      {j.status === "PENDING" && j.attempts > 0 && (
                        <span className="text-xs text-muted-foreground tabular-nums">Thử lại lúc {formatTime(j.runAt)}</span>
                      )}
                    </div>
                  </TableCell>
                  <TableCell>
                    {j.lastError ? (
                      <span className="line-clamp-3 font-mono text-xs break-words text-destructive-foreground" title={j.lastError}>
                        {j.lastError}
                      </span>
                    ) : (
                      <span className="text-muted-foreground">—</span>
                    )}
                  </TableCell>
                  <TableCell className="text-right">
                    {j.status === "FAILED" && (
                      <Button variant="outline" size="sm" onClick={() => void retry(j.id)} loading={busy === j.id} disabled={busy != null}>
                        <RotateCcw aria-hidden />
                        Chạy lại
                      </Button>
                    )}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
        {page && page.items.length === 0 && (
          <EmptyState icon={CircleCheckBig} title={tab === "FAILED" ? "Không có tác vụ lỗi." : "Không có tác vụ nào."} />
        )}
      </div>

      <BulkBar selection={selection} noun="tác vụ">
        <Button
          size="sm"
          onClick={() =>
            void bulk.run("retry", "/admin/jobs/bulk-retry", { ids: selection.selected }, { done: (n) => `Đã xếp lịch chạy lại ${n} tác vụ.`, names })
          }
          loading={bulk.pending === "retry"}
          disabled={busy != null}
        >
          <RotateCcw aria-hidden />
          Chạy lại {selection.selected.length} tác vụ
        </Button>
      </BulkBar>
      <BulkReportDialog report={bulk.report} onClose={bulk.closeReport} />
    </AdminPage>
  );
}

function JobStat({ label, value, danger }: { label: string; value: number | undefined; danger?: boolean }) {
  return (
    <div
      className={cn(
        "flex flex-col gap-1 rounded-card border border-border-soft px-5 py-4",
        danger && "border-destructive-border bg-destructive-soft",
      )}
    >
      <span className={cn("text-sm text-text-secondary", danger && "text-red-800")}>{label}</span>
      {value == null ? (
        <Skeleton className="h-8 w-16" />
      ) : (
        <b className={cn("text-[28px] leading-9 font-semibold tabular-nums", danger && "text-red-900")}>{value}</b>
      )}
    </div>
  );
}
