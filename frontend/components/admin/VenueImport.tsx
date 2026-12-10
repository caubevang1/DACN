"use client";

import { Check, Download } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { FileDrop } from "@/components/common/FileDrop";
import { Notice } from "@/components/common/Notice";
import { PillGroup } from "@/components/common/PillGroup";
import { ResponsiveDialog } from "@/components/common/ResponsiveDialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { ImportReport } from "@/lib/types/admin";
import { cn } from "@/lib/utils";

type Row = { line: number; name: string | null; address: string | null; ward: string | null; result: "add" | "skip" | "error"; note: string };
type Filter = "all" | "error";

const RESULT = {
  add: { label: "Sẽ thêm", variant: "success" },
  skip: { label: "Bỏ qua", variant: "neutral" },
  error: { label: "Lỗi", variant: "danger" },
} as const;

/** Every line of a report in file order: to add, skipped (duplicate) or wrong. */
function rowsOf(r: ImportReport): Row[] {
  return [
    ...r.created.map<Row>((c) => ({
      line: c.line,
      name: c.name,
      address: c.address,
      ward: c.ward,
      result: "add",
      note: [c.chain && `Chuỗi ${c.chain}${c.newChain ? " (mới)" : ""}`, c.hasLocation ? "Có tọa độ" : "Chưa có tọa độ"].filter(Boolean).join(" · "),
    })),
    ...r.skipped.map<Row>((s) => ({ line: s.line, name: s.name, address: null, ward: null, result: "skip", note: s.reason })),
    ...r.errors.map<Row>((e) => ({ line: e.line, name: e.name, address: e.address, ward: e.ward, result: "error", note: e.message })),
  ].sort((a, b) => a.line - b.line);
}

type Props = { open: boolean; onOpenChange: (open: boolean) => void; onImported: () => void };

/**
 * CSV venue import in a dialog: upload, preview (dry run), import. Rows with errors are left out and listed with their
 * name, address and ward so they can be fixed and imported again.
 */
export default function VenueImportDialog({ open, onOpenChange, onImported }: Props) {
  const { authRequest } = useAuth();
  const [file, setFile] = useState<File | null>(null);
  const [report, setReport] = useState<ImportReport | null>(null);
  const [filter, setFilter] = useState<Filter>("all");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  function reset() {
    setFile(null);
    setReport(null);
    setError(null);
    setFilter("all");
  }

  async function send(dryRun: boolean) {
    if (!file) return;
    const body = new FormData();
    body.append("file", file);
    setPending(true);
    setError(null);
    try {
      const result = await authRequest<ImportReport>(`/admin/venues/import?dryRun=${dryRun}`, { method: "POST", body });
      if (dryRun) {
        setReport(result);
        setFilter(result.errors.length > 0 ? "error" : "all");
        return;
      }
      toast.success(`Đã thêm ${result.created.length} quán.`, {
        description: result.errors.length > 0 ? `${result.errors.length} dòng lỗi không được nhập.` : undefined,
      });
      onImported();
      if (result.errors.length > 0) {
        // keep the dialog on the rows that still need fixing
        setReport({ ...result, created: [], skipped: [] });
        setFilter("error");
      } else {
        reset();
        onOpenChange(false);
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Không gửi được tệp");
    } finally {
      setPending(false);
    }
  }

  const rows = report ? rowsOf(report) : [];
  const shown = filter === "all" ? rows : rows.filter((r) => r.result === "error");
  const step = !report ? 1 : report.dryRun ? 2 : 3;

  return (
    <ResponsiveDialog
      open={open}
      onOpenChange={(o) => {
        if (!o) reset();
        onOpenChange(o);
      }}
      title="Nhập quán từ CSV"
      busy={pending}
      className="sm:max-w-[1040px]"
      footer={
        <>
          <span className="mr-auto text-sm text-text-secondary">
            {!report ? (
              <a
                href="/venues-template.csv"
                download
                className="inline-flex items-center gap-1.5 font-semibold text-foreground underline underline-offset-2"
              >
                <Download className="size-4" aria-hidden />
                Tải tệp mẫu
              </a>
            ) : (
              <>
                {report.dryRun ? "Dòng lỗi và dòng trùng sẽ không được nhập" : "Sửa các dòng lỗi trong tệp rồi nhập lại"} ·{" "}
                <button
                  type="button"
                  className="cursor-pointer font-semibold text-foreground underline underline-offset-2"
                  onClick={reset}
                  disabled={pending}
                >
                  Đổi tệp
                </button>
              </>
            )}
          </span>
          {!report ? (
            <Button variant="tool" size="lg" onClick={() => void send(true)} disabled={!file} loading={pending}>
              Xem trước
            </Button>
          ) : report.dryRun ? (
            <Button variant="tool" size="lg" onClick={() => void send(false)} disabled={report.created.length === 0} loading={pending}>
              Nhập <span className="tabular-nums">{report.created.length}</span> quán
            </Button>
          ) : (
            <Button variant="outline" size="lg" onClick={() => onOpenChange(false)}>
              Đóng
            </Button>
          )}
        </>
      }
    >
      <div className="flex flex-col gap-5">
        <ol className="flex flex-wrap items-center gap-3" aria-label="Các bước">
          {["Tải tệp", "Xem trước", "Nhập"].map((label, i) => {
            const n = i + 1;
            const done = n < step;
            return (
              <li key={label} className="flex items-center gap-3">
                {i > 0 && <span className="h-px w-10 bg-zinc-300" aria-hidden />}
                <span
                  className={cn("flex items-center gap-2 text-sm text-text-secondary", n === step && "font-semibold text-foreground")}
                  aria-current={n === step ? "step" : undefined}
                >
                  <i
                    className={cn(
                      "flex size-6 items-center justify-center rounded-full border border-border-soft text-xs not-italic tabular-nums",
                      n === step && "border-foreground bg-foreground text-background",
                      done && "border-success-border bg-success-soft text-emerald-700",
                    )}
                  >
                    {done ? <Check className="size-3.5" aria-hidden /> : n}
                  </i>
                  {label}
                </span>
              </li>
            );
          })}
        </ol>

        {error && <Notice tone="danger">{error}</Notice>}

        {!report ? (
          <>
            <p className="text-sm text-text-secondary">
              Cột: <code className="rounded-sm bg-muted px-1">name,address,ward,lat,lng,phone,chain,fanpage</code> (chỉ{" "}
              <code className="rounded-sm bg-muted px-1">name</code> bắt buộc), mã UTF-8. Quán trùng tên và địa chỉ với quán đã có sẽ được bỏ qua;
              dòng lỗi được bỏ ra, các dòng đúng vẫn được nhập.
            </p>
            <FileDrop file={file} onChange={setFile} disabled={pending} accept=".csv,text/csv" label="chọn tệp CSV" hint="Tệp .csv, mã UTF-8" />
          </>
        ) : (
          <>
            <div className="flex flex-wrap items-center gap-2.5">
              <span className="flex h-8 items-center rounded-full border border-border-soft px-3.5 text-sm">
                {file?.name} · <span className="ml-1 tabular-nums">{report.total}</span>&nbsp;dòng
              </span>
              {report.dryRun ? (
                <Badge variant="success" className="h-8 px-3.5 text-[13px] tabular-nums">
                  {report.created.length} sẽ thêm
                </Badge>
              ) : (
                <Badge variant="success" className="h-8 px-3.5 text-[13px]">
                  Đã nhập các dòng đúng
                </Badge>
              )}
              {report.skipped.length > 0 && (
                <Badge variant="neutral" className="h-8 px-3.5 text-[13px] tabular-nums">
                  {report.skipped.length} bỏ qua (trùng)
                </Badge>
              )}
              <Badge variant="danger" className="h-8 px-3.5 text-[13px] tabular-nums">
                {report.errors.length} lỗi
              </Badge>
              <span className="flex-1" />
              {report.dryRun && (
                <PillGroup
                  value={filter}
                  onChange={setFilter}
                  label="Lọc dòng"
                  size="sm"
                  options={[
                    { value: "all", label: "Tất cả" },
                    { value: "error", label: "Chỉ lỗi" },
                  ]}
                />
              )}
            </div>

            <div className="max-h-[50dvh] overflow-auto rounded-card border border-border-soft">
              <Table className="min-w-[760px]">
                <TableHeader>
                  <TableRow>
                    <TableHead className="w-[7%]">Dòng</TableHead>
                    <TableHead className="w-[27%]">Tên quán</TableHead>
                    <TableHead className="w-[24%]">Địa chỉ</TableHead>
                    <TableHead className="w-[13%]">Phường</TableHead>
                    <TableHead className="w-[13%]">Kết quả</TableHead>
                    <TableHead className="w-[16%]">Ghi chú</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {shown.map((r) => (
                    <TableRow
                      key={`${r.result}-${r.line}`}
                      className={cn(r.result === "error" && "bg-destructive-soft/40", r.result === "skip" && "text-text-secondary")}
                    >
                      <TableCell className="text-text-secondary tabular-nums">{r.line}</TableCell>
                      <TableCell className="font-semibold">
                        {r.name || <span className="font-normal text-destructive-foreground">(trống)</span>}
                      </TableCell>
                      <TableCell>{r.address ?? "—"}</TableCell>
                      <TableCell>{r.ward ?? "—"}</TableCell>
                      <TableCell>
                        <Badge variant={RESULT[r.result].variant} dot>
                          {RESULT[r.result].label}
                        </Badge>
                      </TableCell>
                      <TableCell className={cn("text-sm", r.result === "error" ? "text-destructive-foreground" : "text-text-secondary")}>
                        {r.note || "—"}
                      </TableCell>
                    </TableRow>
                  ))}
                  {shown.length === 0 && (
                    <TableRow>
                      <TableCell colSpan={6} className="py-6 text-center text-sm text-text-secondary">
                        Không có dòng nào.
                      </TableCell>
                    </TableRow>
                  )}
                </TableBody>
              </Table>
            </div>
          </>
        )}
      </div>
    </ResponsiveDialog>
  );
}
