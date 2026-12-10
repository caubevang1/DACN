"use client";

import { Inbox, RefreshCw, Send } from "lucide-react";
import Link from "next/link";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { AdminPage } from "@/components/admin/AdminPage";
import VenuePicker from "@/components/admin/VenuePicker";
import { DatePicker } from "@/components/common/DatePicker";
import { Field, FormField } from "@/components/common/Field";
import { FileDrop } from "@/components/common/FileDrop";
import { EmptyState } from "@/components/common/EmptyState";
import { SkeletonRows } from "@/components/common/Loading";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { Button } from "@/components/ui/button";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { Textarea } from "@/components/ui/textarea";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { AdminVenueRow } from "@/lib/types/admin";
import { CHANNEL_LABEL, formatDate, SOURCE_RESULT_LABEL, type SourceRow } from "@/lib/types/pipeline";
import { jobStatus } from "@/lib/ui/status";
import { cn } from "@/lib/utils";

type Mode = "IMAGE" | "POST";

/** Submits sources to the pipeline and tracks processing. */
export default function SourceIntake() {
  const { authRequest } = useAuth();
  const [venue, setVenue] = useState<AdminVenueRow | null>(null);
  const [mode, setMode] = useState<Mode>("IMAGE");
  const [text, setText] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [postedOn, setPostedOn] = useState("");
  const [url, setUrl] = useState("");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [sources, setSources] = useState<SourceRow[] | null>(null);
  const [reload, setReload] = useState(0);

  const working = sources?.some((s) => s.jobStatus === "PENDING" || s.jobStatus === "RUNNING") ?? false;

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<{ items: SourceRow[] }>("/admin/sources?limit=30")
        .then((page) => !cancelled && setSources(page.items))
        .catch(() => !cancelled && setSources((s) => s ?? []));
    void load();
    // poll while jobs are running so new proposals appear within seconds
    const timer = working ? setInterval(load, 3000) : undefined;
    return () => {
      cancelled = true;
      if (timer) clearInterval(timer);
    };
  }, [authRequest, reload, working]);

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!venue) return setError("Chọn quán trước");
    if (mode === "IMAGE" && !file) return setError("Chọn ảnh bảng giá");
    if (mode === "POST" && !text.trim()) return setError("Dán nội dung bài đăng");
    const form = new FormData();
    form.set("venueId", String(venue.id));
    if (mode === "POST") form.set("text", text.trim());
    if (file) form.set("file", file);
    if (postedOn) form.set("postedOn", postedOn);
    if (url.trim()) form.set("url", url.trim());
    setPending(true);
    setError(null);
    try {
      await authRequest(mode === "IMAGE" ? "/admin/sources/image" : "/admin/sources/post", { method: "POST", body: form });
      toast.success("Đã đưa vào hàng đợi", { description: "Đề xuất sẽ xuất hiện sau vài giây." });
      setText("");
      setFile(null);
      setUrl("");
      setPostedOn("");
      setReload((r) => r + 1);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Gửi thất bại, vui lòng thử lại");
    } finally {
      setPending(false);
    }
  }

  return (
    <AdminPage title="Nguồn" description="Gửi ảnh bảng giá hoặc bài đăng để hệ thống đọc và tạo đề xuất.">
      <div className="flex flex-wrap items-start gap-5">
        <form onSubmit={handleSubmit} className="w-full rounded-lg border bg-card lg:w-[400px] lg:flex-none" noValidate>
          <h2 className="border-b px-5 py-4 text-base font-semibold">Thêm nguồn</h2>
          <div className="flex flex-col gap-4 p-5">
            {error && <Notice tone="danger">{error}</Notice>}
            <Field label="Quán" htmlFor="source-venue">
              <VenuePicker id="source-venue" value={venue} onChange={setVenue} disabled={pending} />
            </Field>
            <div className="flex flex-col gap-1.5">
              <span className="text-[13px] font-medium">Loại nguồn</span>
              <Tabs value={mode} onValueChange={(v) => setMode(v as Mode)}>
                <TabsList className="w-full">
                  <TabsTrigger value="IMAGE" className="flex-1">
                    Ảnh bảng giá
                  </TabsTrigger>
                  <TabsTrigger value="POST" className="flex-1">
                    Bài đăng
                  </TabsTrigger>
                </TabsList>
              </Tabs>
              <p className="text-xs text-muted-foreground">
                {mode === "IMAGE"
                  ? "Gemini đọc bảng giá, so với bảng hiện tại rồi tạo đề xuất chờ duyệt."
                  : "Gemini phân loại bài: đổi giá, sự kiện hay không liên quan."}
              </p>
            </div>
            {mode === "POST" && (
              <Field label="Nội dung bài đăng" htmlFor="source-text">
                <Textarea id="source-text" rows={5} maxLength={20000} value={text} onChange={(e) => setText(e.target.value)} disabled={pending} />
              </Field>
            )}
            <div className="flex flex-col gap-1.5">
              <span className="text-[13px] font-medium">{mode === "IMAGE" ? "Ảnh bảng giá" : "Ảnh kèm bài (không bắt buộc)"}</span>
              <FileDrop file={file} onChange={setFile} disabled={pending} label="chọn tệp" hint="JPG, PNG, WebP · tối đa 10 MB" />
            </div>
            <div className="grid grid-cols-[1fr_1.4fr] gap-3">
              <Field label="Ngày đăng" htmlFor="source-posted">
                <DatePicker id="source-posted" value={postedOn} onChange={setPostedOn} format={formatDate} disabled={pending} />
              </Field>
              <FormField
                label="Đường dẫn gốc"
                name="source-url"
                type="url"
                value={url}
                onChange={(e) => setUrl(e.target.value)}
                placeholder="https://…"
                disabled={pending}
              />
            </div>
            <p className="text-xs text-muted-foreground">
              Ngày đăng dùng làm ngày xác nhận bảng giá. Bài trên fanpage chính thức của quán (đường dẫn khớp fanpage đã khai báo) được ưu tiên hơn dữ
              liệu chủ quán nếu mới hơn.
            </p>
          </div>
          <div className="flex justify-end rounded-b-lg border-t bg-background px-5 py-3">
            <Button type="submit" loading={pending}>
              <Send aria-hidden />
              Gửi xử lý
            </Button>
          </div>
        </form>

        <section className="min-w-0 flex-[1_1_520px] overflow-hidden rounded-lg border bg-card" aria-labelledby="recent-sources">
          <div className="flex items-center justify-between gap-3 border-b px-5 py-3">
            <h2 id="recent-sources" className="text-base font-semibold">
              Nguồn gần đây
            </h2>
            <Button variant="ghost" size="sm" onClick={() => setReload((r) => r + 1)}>
              <RefreshCw className={cn(working && "animate-spin")} aria-hidden />
              Làm mới
            </Button>
          </div>
          {sources === null ? (
            <div className="p-5">
              <SkeletonRows rows={4} />
            </div>
          ) : sources.length === 0 ? (
            <EmptyState icon={Inbox} title="Chưa có nguồn nào." />
          ) : (
            <div className="overflow-x-auto">
              <Table className="min-w-[620px]">
                <TableHeader>
                  <TableRow>
                    <TableHead className="w-[46%]">Nguồn</TableHead>
                    <TableHead className="w-[22%]">Xử lý</TableHead>
                    <TableHead className="w-[32%]">Kết quả</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {sources.map((s) => (
                    <TableRow key={s.id} className="align-top">
                      <TableCell>
                        <div className="flex flex-col gap-0.5">
                          <span className="font-medium">
                            {s.kind === "IMAGE" ? "Ảnh bảng giá" : "Bài đăng"}
                            {s.venueName && ` · ${s.venueName}`}
                          </span>
                          {s.preview && <span className="line-clamp-2 max-w-md text-xs text-zinc-600">{s.preview}</span>}
                          <span className="text-xs text-muted-foreground tabular-nums">
                            #{s.id} · {formatDate(s.postedAt ?? s.collectedAt)} · {CHANNEL_LABEL[s.channel] ?? s.channel}
                          </span>
                        </div>
                      </TableCell>
                      <TableCell>
                        {s.jobStatus ? (
                          <div className="flex flex-col items-start gap-1">
                            <StatusBadge status={jobStatus(s.jobStatus, s.jobAttempts ?? 0)} />
                            {s.jobStatus === "PENDING" && (s.jobAttempts ?? 0) > 0 && (
                              <span className="text-xs text-muted-foreground">thử lại lần {s.jobAttempts}</span>
                            )}
                          </div>
                        ) : (
                          <span className="text-muted-foreground">—</span>
                        )}
                      </TableCell>
                      <TableCell>
                        {s.jobError ? (
                          <span className="line-clamp-3 text-xs text-destructive-foreground">{s.jobError}</span>
                        ) : s.firstPendingProposalId ? (
                          <Link href={`/admin/proposals/${s.firstPendingProposalId}`} className="font-medium text-primary hover:underline">
                            {s.pendingProposals} đề xuất chờ duyệt
                          </Link>
                        ) : s.result ? (
                          <span className="text-muted-foreground">
                            {s.result === "CHANGED" && s.proposals > 0 ? `${s.proposals} đề xuất đã xử lý` : SOURCE_RESULT_LABEL[s.result]}
                          </span>
                        ) : (
                          <span className="text-muted-foreground">—</span>
                        )}
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </div>
          )}
        </section>
      </div>
    </AdminPage>
  );
}
