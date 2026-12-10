"use client";

import { ArrowRight } from "lucide-react";
import { EventView } from "@/components/admin/SourceViews";
import { PillGroup } from "@/components/common/PillGroup";
import { Input } from "@/components/ui/input";
import { formatMoney } from "@/lib/types/booking";
import type { DiffLine, HourView, LineKind } from "@/lib/types/owner";
import type { EventDraft } from "@/lib/types/pipeline";
import { cn } from "@/lib/utils";
import { formatDays, weekdayLong } from "@/lib/venue/format";

export type Action = "ACCEPT" | "DROP";
/** The owner's answer to one price line, with the values as typed. */
export type Choice = { action: Action; price: string; min: string; max: string };

const KIND_LABEL: Record<LineKind, string> = {
  ADDED: "Khung giá mới",
  CHANGED: "Đổi giá",
  REMOVED: "Bỏ khung giá",
  ROOM_TYPE_ADDED: "Loại phòng mới",
  ROOM_TYPE_CHANGED: "Đổi sức chứa",
};

type CardProps = {
  label: React.ReactNode;
  detail?: React.ReactNode;
  action: Action;
  onAction: (a: Action) => void;
  disabled: boolean;
  children: React.ReactNode;
};

/** One change: what it is, old → new, and the owner's "Chấp nhận / Bỏ". */
function ChangeCard({ label, detail, action, onAction, disabled, children }: CardProps) {
  const dropped = action === "DROP";
  return (
    <article className={cn("flex flex-col gap-4 rounded-card border border-border-soft p-5 sm:p-6", dropped && "bg-muted/50")}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className={cn("flex min-w-0 flex-col gap-0.5", dropped && "opacity-60")}>
          <span className="text-sm font-semibold">{label}</span>
          {detail && <span className="text-sm text-text-secondary tabular-nums">{detail}</span>}
        </div>
        <PillGroup
          value={action}
          onChange={onAction}
          label="Áp dụng thay đổi này?"
          size="sm"
          options={[
            { value: "ACCEPT", label: "Chấp nhận", disabled },
            { value: "DROP", label: "Bỏ", disabled },
          ]}
        />
      </div>
      <div className={cn(dropped && "opacity-50")}>{children}</div>
    </article>
  );
}

/** Old value struck through, an arrow, then the new value. */
function OldNew({ old, children }: { old: React.ReactNode | null; children: React.ReactNode }) {
  return (
    <div className="flex flex-wrap items-center gap-3 text-[22px] leading-8 font-semibold tabular-nums">
      {old != null && (
        <>
          <del className="font-normal text-text-secondary decoration-zinc-400">{old}</del>
          <ArrowRight className="size-5 text-text-secondary" aria-hidden />
        </>
      )}
      {children}
    </div>
  );
}

type LineProps = { line: DiffLine; choice: Choice; onChange: (patch: Partial<Choice>) => void; disabled: boolean };

/** A price list line; the new price and capacity stay editable before accepting. */
export function PriceLineCard({ line: l, choice: c, onChange, disabled }: LineProps) {
  const off = disabled || c.action === "DROP";
  const when = l.days ? `${formatDays(l.days)}, ${l.start?.slice(0, 5)}–${l.end?.slice(0, 5)}` : null;
  const old =
    l.kind === "ADDED" || l.kind === "ROOM_TYPE_ADDED"
      ? null
      : l.kind === "ROOM_TYPE_CHANGED"
        ? `${l.oldMin ?? "?"}–${l.oldMax ?? "?"} người`
        : formatMoney(l.oldPrice);

  return (
    <ChangeCard
      label={`${KIND_LABEL[l.kind]} · ${l.roomType}`}
      detail={when}
      action={c.action}
      onAction={(action) => onChange({ action })}
      disabled={disabled}
    >
      <OldNew old={old}>
        {l.kind === "ADDED" || l.kind === "CHANGED" ? (
          <span className="relative w-48">
            <Input
              type="number"
              min={0}
              step={1000}
              className="h-11 pr-14 text-[20px] font-semibold tabular-nums"
              value={c.price}
              disabled={off}
              onChange={(e) => onChange({ price: e.target.value })}
              aria-label={`Giá mới mỗi giờ, ${l.roomType}`}
            />
            <span className="pointer-events-none absolute inset-y-0 right-3 flex items-center text-sm font-normal text-text-secondary">đ/giờ</span>
          </span>
        ) : l.kind === "REMOVED" ? (
          <span>Không còn</span>
        ) : (
          <span className="flex items-center gap-1.5 text-base font-normal">
            <Input
              type="number"
              min={1}
              max={50}
              className="h-11 w-16 text-lg font-semibold tabular-nums"
              value={c.min}
              disabled={off}
              onChange={(e) => onChange({ min: e.target.value })}
              aria-label={`${l.roomType}: số người tối thiểu`}
            />
            –
            <Input
              type="number"
              min={1}
              max={50}
              className="h-11 w-16 text-lg font-semibold tabular-nums"
              value={c.max}
              disabled={off}
              onChange={(e) => onChange({ max: e.target.value })}
              aria-label={`${l.roomType}: số người tối đa`}
            />
            người
          </span>
        )}
      </OldNew>
    </ChangeCard>
  );
}

const dayText = (hours: HourView[], weekday: number) =>
  hours
    .filter((h) => h.weekday === weekday)
    .map((h) => (h.open === "00:00" && h.close === "00:00" ? "24 giờ" : `${h.open}–${h.close}`))
    .join(", ") || "Đóng cửa";

type HoursProps = { current: HourView[]; proposed: HourView[]; problems: string[]; action: Action; onAction: (a: Action) => void; disabled: boolean };

/** A new weekly schedule: only the days that change. */
export function HoursCard({ current, proposed, problems, action, onAction, disabled }: HoursProps) {
  const days = [1, 2, 3, 4, 5, 6, 7].filter((d) => dayText(current, d) !== dayText(proposed, d));
  return (
    <ChangeCard
      label="Giờ mở cửa mới"
      detail={`${days.length} ngày thay đổi, áp dụng cho cả tuần`}
      action={action}
      onAction={onAction}
      disabled={disabled || problems.length > 0}
    >
      <dl className="flex flex-col">
        {days.map((d) => (
          <div key={d} className="flex flex-wrap items-center gap-x-4 gap-y-1 border-b border-divider py-2.5 last:border-0">
            <dt className="w-24 font-semibold">{weekdayLong(d)}</dt>
            <dd className="flex flex-wrap items-center gap-2.5 text-lg tabular-nums">
              <del className="text-text-secondary decoration-zinc-400">{dayText(current, d)}</del>
              <ArrowRight className="size-4 text-text-secondary" aria-hidden />
              <b className="font-semibold">{dayText(proposed, d)}</b>
            </dd>
          </div>
        ))}
      </dl>
      {problems.length > 0 && (
        <ul className="mt-3 list-disc pl-5 text-sm text-destructive-foreground">
          {problems.map((p) => (
            <li key={p}>{p}</li>
          ))}
        </ul>
      )}
    </ChangeCard>
  );
}

type EventProps = { event: EventDraft; onChange: (e: EventDraft) => void; action: Action; onAction: (a: Action) => void; disabled: boolean };

/** A new event or promotion, editable before it goes on the venue page. */
export function EventCard({ event, onChange, action, onAction, disabled }: EventProps) {
  return (
    <ChangeCard label="Sự kiện, ưu đãi mới" detail="Sửa lại nội dung nếu cần trước khi đăng" action={action} onAction={onAction} disabled={disabled}>
      <EventView draft={event} current={[]} editable={!disabled && action === "ACCEPT"} onChange={onChange} />
    </ChangeCard>
  );
}
