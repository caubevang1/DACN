"use client";

import { ExternalLink, FileText, ImageIcon } from "lucide-react";
import { useEffect, useState } from "react";
import { DatePicker } from "@/components/common/DatePicker";
import { Field, FormField } from "@/components/common/Field";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Textarea } from "@/components/ui/textarea";
import { useAuth } from "@/lib/auth/AuthProvider";
import { type CurrentEvent, EVENT_TYPE_LABEL, type EventDraft, formatDate, formatDateTime, type SourceBrief } from "@/lib/types/pipeline";
import type { VenueEvent } from "@/lib/types/venue";
import { eventType } from "@/lib/ui/status";

/** Original post or image of a proposal; {@code filePath} is the token-protected file endpoint. */
export function SourcePanel({ source, filePath }: { source: SourceBrief | null; filePath: string | null }) {
  const { authBlob } = useAuth();
  const [image, setImage] = useState<{ id: number; url?: string; error?: boolean } | null>(null);

  useEffect(() => {
    if (!source?.hasFile || !filePath) return;
    let url: string | undefined;
    let cancelled = false;
    authBlob(filePath)
      .then((blob) => {
        url = URL.createObjectURL(blob);
        if (cancelled) URL.revokeObjectURL(url);
        else setImage({ id: source.id, url });
      })
      .catch(() => !cancelled && setImage({ id: source.id, error: true }));
    return () => {
      cancelled = true;
      if (url) URL.revokeObjectURL(url);
    };
  }, [authBlob, filePath, source?.hasFile, source?.id]);

  if (!source) {
    return (
      <p className="rounded-lg border border-dashed p-4 text-[13px] text-muted-foreground">Đề xuất do hệ thống tự tạo (không có ảnh hay bài gốc).</p>
    );
  }
  const shown = image?.id === source.id ? image : null;
  const Icon = source.kind === "IMAGE" ? ImageIcon : FileText;
  return (
    <div className="flex flex-col gap-3">
      <div className="flex items-start gap-2.5">
        <span className="flex size-7 shrink-0 items-center justify-center rounded-full bg-accent text-primary">
          <Icon className="size-3.5" aria-hidden />
        </span>
        <div className="flex min-w-0 flex-1 flex-col">
          <span className="flex flex-wrap items-center gap-1.5 text-sm font-medium">
            {source.kind === "IMAGE" ? "Ảnh bảng giá" : "Bài đăng"}
            {source.officialFanpage && <Badge variant="info">Fanpage chính thức</Badge>}
          </span>
          <span className="text-xs text-muted-foreground tabular-nums">
            Đăng {source.postedAt ? formatDate(source.postedAt) : "không rõ ngày"} · thu thập {formatDateTime(source.collectedAt)}
          </span>
        </div>
        {source.url && (
          <a
            href={source.url}
            target="_blank"
            rel="noopener noreferrer nofollow"
            className="flex shrink-0 items-center gap-1 text-[13px] text-primary hover:underline"
          >
            Bài gốc
            <ExternalLink className="size-3.5" aria-hidden />
          </a>
        )}
      </div>
      {source.contentText && (
        <blockquote className="max-h-80 overflow-auto rounded-lg border-l-[3px] border-violet-300 bg-background p-3 text-[13px] whitespace-pre-wrap text-zinc-700">
          {source.contentText}
        </blockquote>
      )}
      {source.hasFile &&
        (shown?.url ? (
          <a href={shown.url} target="_blank" rel="noopener noreferrer" title="Mở ảnh cỡ gốc">
            {/* token-protected image, so a blob URL instead of next/image */}
            {/* eslint-disable-next-line @next/next/no-img-element */}
            <img src={shown.url} alt="Ảnh nguồn" className="w-full rounded-[10px] border" />
          </a>
        ) : shown?.error ? (
          <Notice tone="danger">Không tải được ảnh nguồn.</Notice>
        ) : (
          <Skeleton className="aspect-[3/4] w-full rounded-[10px]" aria-label="Đang tải ảnh" />
        ))}
    </div>
  );
}

/** Editable event draft next to the events currently shown. */
export function EventView({
  draft,
  current,
  editable,
  onChange,
}: {
  draft: EventDraft;
  current: CurrentEvent[];
  editable: boolean;
  onChange: (d: EventDraft) => void;
}) {
  const set = (patch: Partial<EventDraft>) => onChange({ ...draft, ...patch });
  return (
    <div className="flex flex-col gap-4">
      {draft.reason && <p className="text-[13px] text-muted-foreground">Lý do mô hình: {draft.reason}</p>}
      <div className="grid gap-4 sm:grid-cols-[200px_1fr]">
        <Field label="Loại" htmlFor="event-type">
          <Select value={draft.type} onValueChange={(type) => set({ type })} disabled={!editable}>
            <SelectTrigger id="event-type" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {Object.entries(EVENT_TYPE_LABEL).map(([v, l]) => (
                <SelectItem key={v} value={v}>
                  {l}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </Field>
        <FormField
          label="Tiêu đề"
          name="event-title"
          value={draft.title}
          maxLength={200}
          disabled={!editable}
          onChange={(e) => set({ title: e.target.value })}
        />
      </div>
      <Field label="Điều kiện" htmlFor="event-conditions">
        <Textarea
          id="event-conditions"
          rows={2}
          value={draft.conditions ?? ""}
          disabled={!editable}
          onChange={(e) => set({ conditions: e.target.value || null })}
        />
      </Field>
      <div className="grid grid-cols-2 gap-4">
        <Field label="Từ ngày" htmlFor="event-start">
          <DatePicker
            id="event-start"
            value={draft.startDate}
            format={formatDate}
            disabled={!editable}
            onChange={(d) => d && set({ startDate: d })}
          />
        </Field>
        <Field label="Đến ngày" htmlFor="event-end">
          <DatePicker
            id="event-end"
            value={draft.endDate}
            format={formatDate}
            from={draft.startDate}
            disabled={!editable}
            onChange={(d) => d && set({ endDate: d, endGuessed: false })}
          />
        </Field>
      </div>
      {draft.endGuessed && <Notice tone="warning">Bài không ghi ngày kết thúc: hệ thống tạm đặt 30 ngày, trang quán sẽ ghi “dự kiến”.</Notice>}
      <div className="flex flex-col gap-2">
        <p className="text-[13px] font-medium">Sự kiện đang hiển thị ở quán</p>
        {current.length === 0 ? (
          <p className="text-[13px] text-muted-foreground">Chưa có.</p>
        ) : (
          <ul className="flex flex-col gap-1.5">
            {current.map((e) => (
              <li key={e.id} className="flex flex-wrap items-center gap-2 text-[13px]">
                <StatusBadge status={eventType(e.type as VenueEvent["type"])} />
                <span className="font-medium">{e.title}</span>
                <span className="text-muted-foreground tabular-nums">
                  {formatDate(e.startDate)} – {formatDate(e.endDate)}
                </span>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}
