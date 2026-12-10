"use client";

import { DownloadCloud, ImageDown, Plug, RefreshCw, Rss, Search } from "lucide-react";
import Link from "next/link";
import { useCallback, useEffect, useMemo, useState } from "react";
import { toast } from "sonner";
import { AdminPage } from "@/components/admin/AdminPage";
import { BulkBar, RowBox, SelectAllBox } from "@/components/admin/bulk/BulkBar";
import { BulkReportDialog } from "@/components/admin/bulk/BulkReportDialog";
import { useBulkAction } from "@/components/admin/bulk/useBulkAction";
import { useSelection } from "@/components/admin/bulk/useSelection";
import { EmptyState } from "@/components/common/EmptyState";
import { PillGroup } from "@/components/common/PillGroup";
import { StatusBadge } from "@/components/common/StatusBadge";
import { VenueThumb } from "@/components/common/VenueThumb";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { formatDateTime, type VenuePageRow } from "@/lib/types/pipeline";
import { jobStatus } from "@/lib/ui/status";

const inFlight = (r: VenuePageRow) => r.lastJobStatus === "PENDING" || r.lastJobStatus === "RUNNING";

type View = "all" | "failed" | "quiet";
const VIEWS: Record<View, (r: VenuePageRow) => boolean> = {
  all: () => true,
  failed: (r) => r.lastJobStatus === "FAILED",
  quiet: (r) => r.posts30d === 0,
};

/** Fanpages collected twice a day by the worker: last run, posts collected, "collect now" per page, for the ticked pages or for all. */
export default function VenuePageList() {
  const { authRequest } = useAuth();
  const [rows, setRows] = useState<VenuePageRow[] | null>(null);
  const [filter, setFilter] = useState("");
  const [view, setView] = useState<View>("all");
  const [reload, setReload] = useState(0);
  const [busy, setBusy] = useState<number | "all" | "avatars" | null>(null);

  const running = rows?.some(inFlight) ?? false;

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<VenuePageRow[]>("/admin/venue-pages")
        .then((r) => !cancelled && setRows(r))
        .catch(() => !cancelled && setRows((r) => r ?? []));
    void load();
    // follow a run in progress (an Apify run takes up to a few minutes)
    const timer = running ? setInterval(load, 5000) : undefined;
    return () => {
      cancelled = true;
      if (timer) clearInterval(timer);
    };
  }, [authRequest, reload, running]);

  async function crawl(row: VenuePageRow) {
    setBusy(row.id);
    try {
      await authRequest(`/admin/venue-pages/${row.id}/crawl`, { method: "POST" });
      toast.success(`Đã xếp lịch thu thập fanpage của ${row.venueName}.`);
      setReload((r) => r + 1);
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Không xếp lịch được");
    } finally {
      setBusy(null);
    }
  }

  /** Queues a job for every eligible page; {@code done} words the toast from the counts. */
  async function queueAll(kind: "all" | "avatars", path: string, done: (queued: number, pages: number) => string) {
    setBusy(kind);
    try {
      const r = await authRequest<{ queued: number; pages: number }>(path, { method: "POST" });
      toast.success(done(r.queued, r.pages));
      setReload((n) => n + 1);
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Không xếp lịch được");
    } finally {
      setBusy(null);
    }
  }

  const crawlAll = () =>
    queueAll("all", "/admin/venue-pages/crawl-all", (queued, pages) =>
      queued > 0 ? `Đã xếp lịch ${queued}/${pages} fanpage.` : "Mọi fanpage đều đang được thu thập hoặc vừa thu thập xong.",
    );

  const fetchAvatars = () =>
    queueAll("avatars", "/admin/venue-pages/avatars", (queued, pages) =>
      queued > 0
        ? `Đã xếp lịch lấy ảnh cho ${queued}/${pages} fanpage, ảnh hiện sau ít phút.`
        : pages === 0
          ? "Không có fanpage nào cần lấy ảnh (quán đã có ảnh tải lên)."
          : "Vừa yêu cầu lấy ảnh, vui lòng đợi một phút.",
    );

  const needle = filter.trim().toLowerCase();
  const shown = useMemo(
    () =>
      (rows ?? []).filter(
        (r) => VIEWS[view](r) && (!needle || r.venueName.toLowerCase().includes(needle) || r.pageUrl.toLowerCase().includes(needle)),
      ),
    [rows, needle, view],
  );
  const ids = useMemo(() => shown.map((r) => r.id), [shown]);
  const names = useMemo(() => new Map(shown.map((r) => [r.id, r.venueName])), [shown]);
  const selection = useSelection(ids);
  const { clear } = selection;
  const bulk = useBulkAction(
    useCallback(() => {
      clear();
      setReload((n) => n + 1);
    }, [clear]),
  );

  return (
    <AdminPage
      title="Fanpage"
      description={
        rows ? (
          <>
            <span className="tabular-nums">{rows.length}</span> fanpage đang theo dõi · thu thập tự động lúc 07:30 và 19:30
          </>
        ) : undefined
      }
      actions={
        <>
          <Button variant="outline" size="sm" onClick={() => void fetchAvatars()} loading={busy === "avatars"} disabled={busy != null}>
            <ImageDown aria-hidden />
            Lấy ảnh đại diện
          </Button>
          <Button variant="outline" size="sm" onClick={() => void crawlAll()} loading={busy === "all"} disabled={busy != null}>
            <DownloadCloud aria-hidden />
            Thu thập tất cả
          </Button>
        </>
      }
    >
      <p className="max-w-3xl text-[13px] text-muted-foreground">
        Worker chỉ đọc bài của trang (không đọc bình luận) và cần APIFY_TOKEN. Bài có giá hoặc ưu đãi thành đề xuất ở trang Đề xuất. Sửa đường dẫn
        fanpage trong trang sửa quán.
      </p>
      <div className="flex flex-wrap items-center gap-2">
        <div className="relative w-full sm:w-80">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
          <Input
            type="search"
            value={filter}
            onChange={(e) => setFilter(e.target.value)}
            placeholder="Lọc theo tên quán hoặc đường dẫn…"
            aria-label="Lọc fanpage"
            className="h-9 pl-9"
          />
        </div>
        <PillGroup
          value={view}
          onChange={setView}
          label="Lọc fanpage theo tình trạng"
          size="sm"
          options={[
            { value: "all", label: "Tất cả" },
            { value: "failed", label: `Có lỗi (${rows?.filter(VIEWS.failed).length ?? 0})` },
            { value: "quiet", label: `Không có bài 30 ngày (${rows?.filter(VIEWS.quiet).length ?? 0})` },
          ]}
        />
        {rows && (needle || view !== "all") && (
          <span className="text-[13px] text-muted-foreground tabular-nums">
            {shown.length}/{rows.length} trang
          </span>
        )}
        <Button variant="ghost" size="sm" className="ml-auto" onClick={() => setReload((r) => r + 1)}>
          <RefreshCw aria-hidden />
          Làm mới
        </Button>
      </div>

      <div className="overflow-hidden rounded-lg border bg-card">
        <div className="overflow-x-auto">
          <Table className="min-w-[880px]">
            <TableHeader>
              <TableRow>
                <TableHead className="w-10">
                  <SelectAllBox selection={selection} label="Chọn mọi fanpage đang hiện" />
                </TableHead>
                <TableHead className="w-[30%]">Quán · fanpage</TableHead>
                <TableHead className="w-[24%]">Bài mới nhất</TableHead>
                <TableHead className="w-[10%]">Bài 30 ngày</TableHead>
                <TableHead className="w-[24%]">Lần thu thập cuối</TableHead>
                <TableHead className="w-[12%]">
                  <span className="sr-only">Thao tác</span>
                </TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {rows === null &&
                Array.from({ length: 5 }, (_, i) => (
                  <TableRow key={i}>
                    <TableCell colSpan={6}>
                      <Skeleton className="h-8 w-full" />
                    </TableCell>
                  </TableRow>
                ))}
              {shown.map((r) => {
                const active = r.venueStatus === "ACTIVE";
                const flying = inFlight(r);
                return (
                  <TableRow key={r.id} className="align-top" data-state={selection.has(r.id) ? "selected" : undefined}>
                    <TableCell>
                      <RowBox selection={selection} id={r.id} label={`Chọn fanpage ${r.venueName}`} />
                    </TableCell>
                    <TableCell>
                      <div className="flex items-start gap-3">
                        <VenueThumb name={r.venueName} src={r.avatarUrl} muted={!active} className="size-9 rounded-md text-xs" />
                        <div className="flex min-w-0 flex-col gap-0.5">
                          <span className="flex flex-wrap items-center gap-1.5">
                            <Link href={`/venues/${r.venueSlug}`} className="font-medium hover:text-primary hover:underline">
                              {r.venueName}
                            </Link>
                            {!active && <Badge variant="neutral">Không hiển thị</Badge>}
                            {r.connected && (
                              <Badge variant="info">
                                <Plug aria-hidden />
                                Graph API
                              </Badge>
                            )}
                          </span>
                          <a
                            href={r.pageUrl}
                            target="_blank"
                            rel="noopener noreferrer nofollow"
                            className="max-w-xs truncate text-xs text-primary hover:underline"
                          >
                            {r.pageUrl.replace(/^https?:\/\/(www\.)?/, "")}
                          </a>
                        </div>
                      </div>
                    </TableCell>
                    <TableCell>
                      {r.lastPostAt ? (
                        <div className="flex flex-col gap-0.5">
                          <span className="line-clamp-2 text-[13px]">{r.latestPostText ?? "Bài không có chữ"}</span>
                          <span className="text-xs text-muted-foreground tabular-nums">{formatDateTime(r.lastPostAt)}</span>
                        </div>
                      ) : (
                        <span className="text-[13px] text-muted-foreground">{r.lastJobStatus ? "Chưa có bài" : "Chưa thu thập"}</span>
                      )}
                    </TableCell>
                    <TableCell>
                      <b className={r.posts30d === 0 ? "font-semibold text-muted-foreground tabular-nums" : "font-semibold tabular-nums"}>
                        {r.posts30d}
                      </b>
                    </TableCell>
                    <TableCell>
                      {r.lastJobStatus ? (
                        <div className="flex flex-col items-start gap-1">
                          <span className="flex items-center gap-2">
                            <StatusBadge status={jobStatus(r.lastJobStatus)} />
                            <span className="text-xs text-muted-foreground tabular-nums">{formatDateTime(r.lastJobAt)}</span>
                          </span>
                          {r.lastJobError && <span className="line-clamp-2 text-xs text-destructive-foreground">{r.lastJobError}</span>}
                        </div>
                      ) : (
                        <span className="text-muted-foreground">—</span>
                      )}
                    </TableCell>
                    <TableCell className="text-right">
                      {active && (
                        <Button
                          variant="outline"
                          size="sm"
                          onClick={() => void crawl(r)}
                          loading={busy === r.id}
                          disabled={flying || busy != null}
                          aria-label={`Thu thập ngay fanpage ${r.venueName}`}
                        >
                          {flying ? "Đang thu thập…" : "Thu thập ngay"}
                        </Button>
                      )}
                    </TableCell>
                  </TableRow>
                );
              })}
            </TableBody>
          </Table>
        </div>
        {rows && shown.length === 0 && (
          <EmptyState
            icon={Rss}
            title={needle ? "Không có fanpage nào khớp." : "Chưa có fanpage nào."}
            description="Thêm đường dẫn fanpage trong trang sửa quán."
          />
        )}
      </div>

      <BulkBar selection={selection} noun="fanpage">
        <Button
          variant="outline"
          size="sm"
          onClick={() =>
            void bulk.run(
              "avatars",
              "/admin/venue-pages/bulk-avatars",
              { ids: selection.selected },
              { done: (n) => `Đã xếp lịch lấy ảnh cho ${n} fanpage, ảnh hiện sau ít phút.`, names },
            )
          }
          loading={bulk.pending === "avatars"}
          disabled={bulk.pending != null || busy != null}
        >
          <ImageDown aria-hidden />
          Lấy ảnh đại diện
        </Button>
        <Button
          size="sm"
          onClick={() =>
            void bulk.run(
              "crawl",
              "/admin/venue-pages/bulk-crawl",
              { ids: selection.selected },
              { done: (n) => `Đã xếp lịch thu thập ${n} fanpage.`, names },
            )
          }
          loading={bulk.pending === "crawl"}
          disabled={bulk.pending != null || busy != null}
        >
          <DownloadCloud aria-hidden />
          Thu thập {selection.selected.length} fanpage
        </Button>
      </BulkBar>
      <BulkReportDialog report={bulk.report} onClose={bulk.closeReport} />
    </AdminPage>
  );
}
