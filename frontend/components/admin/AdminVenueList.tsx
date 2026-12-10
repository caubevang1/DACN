"use client";

import { ChevronDown, CircleAlert, Copy, Ellipsis, ExternalLink, MapPin, MapPinned, Pencil, Plus, Search, Store, Upload } from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { AdminPage } from "@/components/admin/AdminPage";
import { BulkBar, RowBox, SelectAllBox } from "@/components/admin/bulk/BulkBar";
import { BulkReportDialog } from "@/components/admin/bulk/BulkReportDialog";
import { useBulkAction } from "@/components/admin/bulk/useBulkAction";
import { useSelection } from "@/components/admin/bulk/useSelection";
import JobTrigger from "@/components/admin/JobTrigger";
import VenueImportDialog from "@/components/admin/VenueImport";
import { ConfirmDialog } from "@/components/common/ConfirmDialog";
import { EmptyState } from "@/components/common/EmptyState";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { VenueThumb } from "@/components/common/VenueThumb";
import { Avatar } from "@/components/layout/UserMenu";
import { Button } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { Input } from "@/components/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { ApiError, apiRequest } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { type AdminVenuePage, STATUS_LABEL, type VenueStatus } from "@/lib/types/admin";
import type { WardCount } from "@/lib/types/venue";
import { venueRecordStatus } from "@/lib/ui/status";
import { cn } from "@/lib/utils";

const PAGE_SIZE = 50;
const ALL = "__all";

type Query = { q: string; status: string; ward: string; missingLocation: boolean; hasOwner: boolean; page: number };
const NO_FILTER: Query = { q: "", status: ALL, ward: ALL, missingLocation: false, hasOwner: false, page: 0 };
type SettableStatus = Exclude<VenueStatus, "MERGED">;

/** Bulk status change: menu label and what the admin is told before confirming. */
const STATUS_CHANGE: Record<SettableStatus, { label: string; effect: string }> = {
  ACTIVE: { label: "Hiển thị", effect: "Quán sẽ xuất hiện trên trang công khai và trong tìm kiếm." },
  HIDDEN: { label: "Ẩn", effect: "Quán sẽ không còn xuất hiện trên trang công khai. Có thể hiển thị lại bất cứ lúc nào." },
  CLOSED: { label: "Đánh dấu đóng cửa", effect: "Trang quán sẽ báo đã đóng cửa và quán rời khỏi kết quả tìm kiếm." },
};
type Result = { key: string; data?: AdminVenuePage; error?: string };

/**
 * Admin venue table: counts, search (name, address, chain), filters, paging; rows open the editor; ticked rows change
 * status or get geocoded together. ?import=1 opens the CSV import.
 */
export default function AdminVenueList() {
  const { authRequest } = useAuth();
  const router = useRouter();
  const pathname = usePathname();
  const importing = useSearchParams().has("import");
  const setImporting = (on: boolean) => router.replace(on ? `${pathname}?import=1` : pathname, { scroll: false });
  const [query, setQuery] = useState<Query>(NO_FILTER);
  const [text, setText] = useState("");
  const [result, setResult] = useState<Result | null>(null);
  const [wards, setWards] = useState<WardCount[]>([]);
  const [reload, setReload] = useState(0);
  const [asking, setAsking] = useState<SettableStatus | null>(null);
  const key = JSON.stringify(query) + reload;

  useEffect(() => {
    apiRequest<WardCount[]>("/venues/wards")
      .then(setWards)
      .catch(() => {});
  }, []);

  // search as you type, a moment after the last key
  useEffect(() => {
    const t = setTimeout(() => setQuery((q) => (q.q === text.trim() ? q : { ...q, q: text.trim(), page: 0 })), 300);
    return () => clearTimeout(t);
  }, [text]);

  useEffect(() => {
    let cancelled = false;
    const params = new URLSearchParams({ page: String(query.page), size: String(PAGE_SIZE) });
    if (query.q) params.set("q", query.q);
    if (query.status !== ALL) params.set("status", query.status);
    if (query.ward !== ALL) params.set("ward", query.ward);
    if (query.missingLocation) params.set("missingLocation", "true");
    if (query.hasOwner) params.set("hasOwner", "true");
    authRequest<AdminVenuePage>(`/admin/venues?${params}`)
      .then((data) => !cancelled && setResult({ key, data }))
      .catch((e: unknown) => !cancelled && setResult({ key, error: e instanceof ApiError ? e.message : "Không tải được danh sách" }));
    return () => {
      cancelled = true;
    };
  }, [authRequest, key, query]);

  const loading = result?.key !== key;
  const page = result?.data;
  const totalPages = page ? Math.max(1, Math.ceil(page.total / page.size)) : 1;
  const filtered = JSON.stringify({ ...query, page: 0 }) !== JSON.stringify(NO_FILTER);
  const toggle = (key: "missingLocation" | "hasOwner") => setQuery((q) => ({ ...q, [key]: !q[key], page: 0 }));
  const shownPage = loading ? undefined : page;
  const ids = useMemo(() => shownPage?.items.filter((v) => v.status !== "MERGED").map((v) => v.id) ?? [], [shownPage]);
  const names = useMemo(() => new Map(page?.items.map((v) => [v.id, v.name]) ?? []), [page]);
  const selection = useSelection(ids);
  const { clear } = selection;
  const bulk = useBulkAction(
    useCallback(() => {
      clear();
      setReload((n) => n + 1);
    }, [clear]),
  );
  const count = selection.selected.length;

  async function changeStatus(status: SettableStatus) {
    const done = (n: number) => `Đã chuyển ${n} quán sang "${STATUS_LABEL[status]}".`;
    if (await bulk.run("status", "/admin/venues/bulk-status", { ids: selection.selected, status }, { done, names })) setAsking(null);
  }

  return (
    <AdminPage
      title="Quán"
      actions={
        <>
          {page && page.missingLocation > 0 && (
            <JobTrigger
              path="/admin/venues/geocode-missing"
              label={`Tìm tọa độ (${page.missingLocation} quán)`}
              done="Đã xếp hàng tìm tọa độ, kết quả sẽ thành đề xuất để duyệt."
              icon={<MapPinned aria-hidden />}
            />
          )}
          <JobTrigger path="/admin/venues/scan-duplicates" label="Quét quán trùng" done="Đã đưa vào hàng đợi." icon={<Copy aria-hidden />} />
          <Button variant="outline" size="sm" onClick={() => setImporting(true)}>
            <Upload aria-hidden />
            Nhập CSV
          </Button>
          <Button asChild size="sm">
            <Link href="/admin/venues/new">
              <Plus aria-hidden />
              Thêm quán
            </Link>
          </Button>
        </>
      }
    >
      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <Stat label="Tổng số quán" value={page?.stats.all} />
        <Stat label="Đang hiển thị" value={page?.stats.active} />
        <Stat
          label="Thiếu tọa độ"
          value={page?.stats.missingLocation}
          warn={(page?.stats.missingLocation ?? 0) > 0}
          pressed={query.missingLocation}
          onClick={() => toggle("missingLocation")}
        />
        <Stat label="Có chủ quán" value={page?.stats.withOwner} pressed={query.hasOwner} onClick={() => toggle("hasOwner")} />
      </div>

      <div className="flex flex-wrap gap-2">
        <div className="relative w-full sm:w-80">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
          <Input
            type="search"
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder="Tìm theo tên, địa chỉ, chuỗi"
            aria-label="Tìm quán"
            className="h-9 pl-9"
          />
        </div>
        <Select value={query.status} onValueChange={(status) => setQuery((q) => ({ ...q, status, page: 0 }))}>
          <SelectTrigger size="sm" className="h-9 w-44" aria-label="Trạng thái">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={ALL}>Mọi trạng thái</SelectItem>
            {(Object.keys(STATUS_LABEL) as VenueStatus[]).map((s) => (
              <SelectItem key={s} value={s}>
                {STATUS_LABEL[s]}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
        <Select value={query.ward} onValueChange={(ward) => setQuery((q) => ({ ...q, ward, page: 0 }))}>
          <SelectTrigger size="sm" className="h-9 w-44" aria-label="Phường">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={ALL}>Mọi phường</SelectItem>
            {wards.map((w) => (
              <SelectItem key={w.ward} value={w.ward}>
                {w.ward}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
        <FilterPill on={query.missingLocation} onClick={() => toggle("missingLocation")}>
          Thiếu tọa độ
        </FilterPill>
        <FilterPill on={query.hasOwner} onClick={() => toggle("hasOwner")}>
          Có chủ quán
        </FilterPill>
      </div>

      {result?.error && <Notice tone="danger">{result.error}</Notice>}

      <div className="overflow-hidden rounded-lg border bg-card">
        <div className={cn("overflow-x-auto transition-opacity", loading && page && "opacity-60")}>
          <Table className="min-w-[860px]">
            <TableHeader>
              <TableRow>
                <TableHead className="w-10">
                  <SelectAllBox selection={selection} label="Chọn mọi quán trên trang" />
                </TableHead>
                <TableHead className="w-[32%]">Quán</TableHead>
                <TableHead className="w-[14%]">Phường</TableHead>
                <TableHead className="w-[14%]">Trạng thái</TableHead>
                <TableHead className="w-[14%]">Vị trí</TableHead>
                <TableHead className="w-[18%]">Chủ quán</TableHead>
                <TableHead className="w-[8%]">
                  <span className="sr-only">Thao tác</span>
                </TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {!page &&
                !result?.error &&
                Array.from({ length: 6 }, (_, i) => (
                  <TableRow key={i}>
                    <TableCell colSpan={7}>
                      <Skeleton className="h-8 w-full" />
                    </TableCell>
                  </TableRow>
                ))}
              {page?.items.map((v) => (
                <TableRow key={v.id} data-state={selection.has(v.id) ? "selected" : undefined}>
                  <TableCell>{v.status !== "MERGED" && <RowBox selection={selection} id={v.id} label={`Chọn ${v.name}`} />}</TableCell>
                  <TableCell>
                    <div className="flex items-center gap-3">
                      <VenueThumb
                        name={v.name}
                        src={v.avatarUrl}
                        muted={v.status === "CLOSED" || v.status === "MERGED"}
                        className={cn("size-11 shrink-0 rounded-[10px] text-sm", v.status === "HIDDEN" && "opacity-60")}
                      />
                      <div className="flex min-w-0 flex-col">
                        <Link href={`/admin/venues/${v.id}`} className="font-semibold hover:underline">
                          {v.name}
                        </Link>
                        <span className="truncate text-sm text-text-secondary">
                          {v.address ?? v.slug}
                          {v.chain && ` · ${v.chain}`}
                        </span>
                      </div>
                    </div>
                  </TableCell>
                  <TableCell>{v.ward ?? <span className="text-muted-foreground">—</span>}</TableCell>
                  <TableCell>
                    <StatusBadge status={venueRecordStatus(v.status)} />
                  </TableCell>
                  <TableCell>
                    {v.hasLocation ? (
                      <span className="flex items-center gap-1.5 text-[13px] whitespace-nowrap">
                        <MapPin className="size-4 text-success-dot" aria-hidden />
                        Đã ghim
                      </span>
                    ) : (
                      <span className="flex items-center gap-1.5 text-[13px] whitespace-nowrap text-amber-800">
                        <CircleAlert className="size-4" aria-hidden />
                        Thiếu tọa độ
                      </span>
                    )}
                  </TableCell>
                  <TableCell>
                    {v.ownerEmail ? (
                      <span className="flex items-center gap-2" title={v.ownerEmail}>
                        <Avatar name={v.ownerName ?? v.ownerEmail} className="size-6 text-[10px]" />
                        <span className="truncate">{v.ownerName ?? v.ownerEmail}</span>
                      </span>
                    ) : (
                      <span className="text-muted-foreground">—</span>
                    )}
                  </TableCell>
                  <TableCell className="text-right">
                    <DropdownMenu>
                      <DropdownMenuTrigger asChild>
                        <Button variant="ghost" size="icon-sm" aria-label={`Thao tác với ${v.name}`}>
                          <Ellipsis aria-hidden />
                        </Button>
                      </DropdownMenuTrigger>
                      <DropdownMenuContent align="end">
                        <DropdownMenuItem asChild>
                          <Link href={`/admin/venues/${v.id}`}>
                            <Pencil aria-hidden />
                            Sửa quán
                          </Link>
                        </DropdownMenuItem>
                        {v.status !== "MERGED" && (
                          <DropdownMenuItem asChild>
                            <Link href={`/venues/${v.slug}`} target="_blank">
                              <ExternalLink aria-hidden />
                              Xem trang quán
                            </Link>
                          </DropdownMenuItem>
                        )}
                      </DropdownMenuContent>
                    </DropdownMenu>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </div>
        {page && page.items.length === 0 && (
          <EmptyState
            icon={Store}
            title={filtered ? "Không có quán nào khớp bộ lọc." : "Chưa có quán nào."}
            action={
              filtered ? (
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => {
                    setText("");
                    setQuery(NO_FILTER);
                  }}
                >
                  Xóa bộ lọc
                </Button>
              ) : undefined
            }
          />
        )}
        {page && page.total > 0 && (
          <div className="flex flex-wrap items-center justify-between gap-3 border-t px-4 py-2.5">
            <span className="text-[13px] text-muted-foreground tabular-nums">
              {page.page * page.size + 1}–{page.page * page.size + page.items.length} trong {page.total}
            </span>
            {totalPages > 1 && (
              <nav className="flex items-center gap-2" aria-label="Phân trang">
                <Button variant="outline" size="sm" disabled={query.page === 0} onClick={() => setQuery((q) => ({ ...q, page: q.page - 1 }))}>
                  Trước
                </Button>
                <span className="px-2 text-[13px] tabular-nums">
                  Trang <b>{query.page + 1}</b>/{totalPages}
                </span>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={query.page + 1 >= totalPages}
                  onClick={() => setQuery((q) => ({ ...q, page: q.page + 1 }))}
                >
                  Sau
                </Button>
              </nav>
            )}
          </div>
        )}
      </div>

      <BulkBar selection={selection} noun="quán">
        <Button
          variant="outline"
          size="sm"
          onClick={() =>
            void bulk.run(
              "geocode",
              "/admin/venues/bulk-geocode",
              { ids: selection.selected },
              { done: (n) => `Đã xếp hàng tìm tọa độ cho ${n} quán, kết quả sẽ thành đề xuất để duyệt.`, names },
            )
          }
          loading={bulk.pending === "geocode"}
          disabled={bulk.pending != null}
        >
          <MapPinned aria-hidden />
          Tìm tọa độ
        </Button>
        <DropdownMenu>
          <DropdownMenuTrigger asChild>
            <Button size="sm" disabled={bulk.pending != null}>
              Đổi trạng thái
              <ChevronDown aria-hidden />
            </Button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end">
            {(Object.keys(STATUS_CHANGE) as SettableStatus[]).map((s) => (
              <DropdownMenuItem key={s} onSelect={() => setAsking(s)}>
                {STATUS_CHANGE[s].label}
              </DropdownMenuItem>
            ))}
          </DropdownMenuContent>
        </DropdownMenu>
      </BulkBar>

      <ConfirmDialog
        open={asking != null}
        onOpenChange={(o) => !o && setAsking(null)}
        title={asking ? `${STATUS_CHANGE[asking].label} ${count} quán?` : ""}
        description={asking ? `${STATUS_CHANGE[asking].effect} Quán đã ở trạng thái này được bỏ qua.` : undefined}
        confirmLabel={asking ? STATUS_CHANGE[asking].label : ""}
        destructive={asking !== "ACTIVE"}
        pending={bulk.pending === "status"}
        onConfirm={() => asking && void changeStatus(asking)}
      />
      <BulkReportDialog report={bulk.report} onClose={bulk.closeReport} />
      <VenueImportDialog open={importing} onOpenChange={setImporting} onImported={() => setReload((n) => n + 1)} />
    </AdminPage>
  );
}

type StatProps = { label: string; value: number | undefined; warn?: boolean; pressed?: boolean; onClick?: () => void };

/** A count over every venue; the clickable ones switch the matching filter. */
function Stat({ label, value, warn, pressed, onClick }: StatProps) {
  const body = (
    <>
      <span className={cn("text-sm text-text-secondary", warn && "text-amber-800")}>{label}</span>
      {value == null ? (
        <Skeleton className="h-8 w-16" />
      ) : (
        <b className={cn("text-[28px] leading-9 font-semibold tabular-nums", warn && "text-amber-900")}>{value}</b>
      )}
    </>
  );
  const cls = cn(
    "flex flex-col gap-1 rounded-card border border-border-soft px-5 py-4 text-left",
    warn && "border-warning-border bg-warning-soft",
    pressed && "border-2 border-foreground px-[19px] py-[15px]",
  );
  return onClick ? (
    <button type="button" aria-pressed={pressed} onClick={onClick} className={cn(cls, "cursor-pointer transition-colors hover:border-foreground")}>
      {body}
    </button>
  ) : (
    <div className={cls}>{body}</div>
  );
}

function FilterPill({ on, onClick, children }: { on: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button
      type="button"
      aria-pressed={on}
      onClick={onClick}
      className={cn(
        "flex h-9 cursor-pointer items-center rounded-full border border-border-soft px-4 text-sm hover:border-foreground",
        on && "border-2 border-foreground px-[15px] font-semibold",
      )}
    >
      {children}
    </button>
  );
}
