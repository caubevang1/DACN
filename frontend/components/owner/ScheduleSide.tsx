"use client";

import { CalendarPlus, Clock, Lock, TriangleAlert, UserCheck } from "lucide-react";
import { useState } from "react";
import { ConfirmDialog } from "@/components/common/ConfirmDialog";
import { FormField } from "@/components/common/Field";
import { StatusBadge } from "@/components/common/StatusBadge";
import { Avatar } from "@/components/layout/UserMenu";
import { Button } from "@/components/ui/button";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { ToggleGroup, ToggleGroupItem } from "@/components/ui/toggle-group";
import type { Booking } from "@/lib/types/booking";
import { KIND_LABEL, formatMoney } from "@/lib/types/booking";
import { formatTime } from "@/lib/types/pipeline";
import { canCheckIn } from "@/lib/owner/bookingPhase";
import { bookingStatus } from "@/lib/ui/status";
import { who } from "./ScheduleBoard";

/** Runs a booking action: path under the booking, body, message on success. */
export type BookingAction = (path: string, body: unknown, done: string) => void;

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="flex justify-between gap-3 border-b border-divider py-3 text-sm">
      <span className="text-text-secondary">{label}</span>
      <span className="text-right">{children}</span>
    </div>
  );
}

type DetailProps = {
  booking: Booking;
  /** other rooms of the same request still waiting, confirmed or rejected together with this one */
  together: Booking[];
  now: number;
  busy: boolean;
  onAction: BookingAction;
};

/** One booking: who, when, money, and what the owner can do with it now. */
export function BookingDetail({ booking: b, together, now, busy, onAction }: DetailProps) {
  const [extend, setExtend] = useState("60");
  const [confirmCancel, setConfirmCancel] = useState(false);
  const pending = b.status === "PENDING" && b.expiresAt != null && Date.parse(b.expiresAt) > now;
  const live = b.status === "CONFIRMED" && Date.parse(b.end) > now;
  const removeLabel = b.kind === "ONLINE" ? "Hủy đơn" : b.kind === "BLOCK" ? "Mở khóa khung giờ" : "Xóa khỏi lịch";
  const checkIn = canCheckIn(b, now);

  return (
    <div className="flex flex-col">
      <div className="flex items-center justify-between gap-3 pb-2">
        <span className="text-sm text-text-secondary">{KIND_LABEL[b.kind]}</span>
        {b.checkedInAt ? (
          <StatusBadge status={{ label: "Khách đã đến", variant: "success", dot: true }} />
        ) : (
          <StatusBadge status={bookingStatus(b, now)} />
        )}
      </div>
      {b.kind !== "BLOCK" && (
        <div className="flex items-center gap-3.5 pt-2 pb-4">
          <Avatar name={who(b)} className="size-14 text-lg" />
          <div className="flex min-w-0 flex-col">
            <b className="truncate text-lg font-semibold">{who(b)}</b>
            {b.contactPhone && (
              <a href={`tel:${b.contactPhone.replace(/\s/g, "")}`} className="text-sm font-medium tabular-nums underline underline-offset-2">
                {b.contactPhone}
              </a>
            )}
          </div>
        </div>
      )}
      {b.partySize != null && <Row label="Số người">{b.partySize} người</Row>}
      <Row label="Phòng">
        {b.roomName} <span className="text-muted-foreground">({b.roomType})</span>
      </Row>
      <Row label="Thời gian">
        <span className="tabular-nums">
          {formatTime(b.start)} – {formatTime(b.end)}
        </span>
      </Row>
      {b.kind !== "BLOCK" && (
        <Row label="Tiền phòng">
          <b className="font-semibold tabular-nums">{formatMoney(b.priceTotal)}</b>
          {b.priceDetail.length > 1 && (
            <span className="block text-xs text-muted-foreground tabular-nums">
              {b.priceDetail.map((l) => `${l.from}–${l.to}: ${formatMoney(l.pricePerHour)}/giờ`).join(" · ")}
            </span>
          )}
        </Row>
      )}

      {pending && together.length > 0 && (
        <Row label="Cùng lần đặt">
          {together.map((o) => (
            <span key={o.id} className="block tabular-nums">
              {o.roomName} · {formatTime(o.start)} – {formatTime(o.end)}
            </span>
          ))}
        </Row>
      )}

      {pending && together.length > 0 && (
        <>
          <span className="flex items-center gap-1.5 pt-3.5 pb-1 text-sm text-amber-700">
            <TriangleAlert className="size-4" aria-hidden />
            Hết hạn giữ chỗ lúc <b className="tabular-nums">{formatTime(b.expiresAt!)}</b>
          </span>
          {/* the whole request first, on two rows: the labels do not fit side by side in the panel */}
          <div className="mt-3 flex flex-col gap-2">
            <Button
              variant="tool"
              size="lg"
              loading={busy}
              onClick={() => onAction("confirm-request", undefined, `Đã xác nhận ${together.length + 1} phòng, khách sẽ được báo.`)}
            >
              Xác nhận cả {together.length + 1} phòng
            </Button>
            <Button
              variant="outline"
              size="lg"
              disabled={busy}
              onClick={() => onAction("reject-request", undefined, `Đã từ chối ${together.length + 1} phòng, khách sẽ được báo.`)}
            >
              Từ chối cả {together.length + 1} phòng
            </Button>
          </div>
          <div className="mt-1.5 flex justify-between gap-2">
            <Button
              variant="link"
              size="sm"
              className="px-0 text-muted-foreground"
              disabled={busy}
              onClick={() => onAction("reject", undefined, "Đã từ chối phòng này, khách sẽ được báo.")}
            >
              Chỉ từ chối phòng này
            </Button>
            <Button
              variant="link"
              size="sm"
              className="px-0"
              disabled={busy}
              onClick={() => onAction("confirm", undefined, "Đã xác nhận phòng này, khách sẽ được báo.")}
            >
              Chỉ xác nhận phòng này
            </Button>
          </div>
        </>
      )}

      {pending && together.length === 0 && (
        <>
          <span className="flex items-center gap-1.5 pt-3.5 pb-1 text-sm text-amber-700">
            <TriangleAlert className="size-4" aria-hidden />
            Hết hạn giữ chỗ lúc <b className="tabular-nums">{formatTime(b.expiresAt!)}</b>
          </span>
          <div className="mt-3 flex gap-2 [&>*]:flex-1">
            <Button variant="outline" size="lg" disabled={busy} onClick={() => onAction("reject", undefined, "Đã từ chối đơn, khách sẽ được báo.")}>
              Từ chối
            </Button>
            <Button variant="tool" size="lg" loading={busy} onClick={() => onAction("confirm", undefined, "Đã xác nhận đơn, khách sẽ được báo.")}>
              Xác nhận
            </Button>
          </div>
        </>
      )}

      {checkIn && (
        <Button
          variant="tool"
          size="lg"
          className="mt-4 w-full"
          loading={busy}
          onClick={() => onAction("check-in", undefined, "Đã ghi nhận khách đến.")}
        >
          <UserCheck aria-hidden />
          Ghi nhận khách đã đến
        </Button>
      )}

      {(pending || live) && (
        <div className="mt-3 flex items-center gap-2">
          <Select value={extend} onValueChange={setExtend}>
            <SelectTrigger size="sm" className="w-28" aria-label="Thời gian gia hạn">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {["30", "60", "90", "120"].map((m) => (
                <SelectItem key={m} value={m}>
                  +{m} phút
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <Button
            variant="outline"
            size="sm"
            disabled={busy}
            onClick={() => onAction("extend", { minutes: Number(extend) }, `Đã gia hạn thêm ${extend} phút.`)}
          >
            <Clock aria-hidden />
            Gia hạn
          </Button>
        </div>
      )}

      {live && (
        <>
          {b.kind === "BLOCK" ? (
            <Button variant="outline" size="lg" className="mt-4 w-full" onClick={() => setConfirmCancel(true)}>
              <Lock aria-hidden />
              {removeLabel}
            </Button>
          ) : (
            <Button variant="link" size="sm" className="mt-4 self-start px-0 text-red-700 hover:text-red-800" onClick={() => setConfirmCancel(true)}>
              {removeLabel}
            </Button>
          )}
          <ConfirmDialog
            open={confirmCancel}
            onOpenChange={setConfirmCancel}
            title={`${removeLabel}?`}
            description={
              b.kind === "ONLINE"
                ? `${who(b)}, ${b.roomName} ${formatTime(b.start)}–${formatTime(b.end)}. Khách sẽ được báo ngay.`
                : `${b.roomName} ${formatTime(b.start)}–${formatTime(b.end)} sẽ trống lại cho khách đặt.`
            }
            confirmLabel={removeLabel}
            cancelLabel="Quay lại"
            destructive
            pending={busy}
            onConfirm={() => {
              onAction("cancel", undefined, b.kind === "ONLINE" ? "Đã hủy đơn." : "Đã xóa khỏi lịch.");
              setConfirmCancel(false);
            }}
          />
        </>
      )}
    </div>
  );
}

type ManualProps = {
  roomName: string;
  timeText: string;
  kind: "WALK_IN" | "BLOCK";
  onKind: (kind: "WALK_IN" | "BLOCK") => void;
  busy: boolean;
  /** trimmed, empty when not given; only used for a walk-in */
  onSubmit: (contact: { name: string; phone: string }) => void;
  onClear: () => void;
};

/** Selected free time: record a walk-in customer or block the slot. */
export function ManualForm({ roomName, timeText, kind, onKind, busy, onSubmit, onClear }: ManualProps) {
  const [name, setName] = useState("");
  const [phone, setPhone] = useState("");
  const optional = <span className="font-normal text-muted-foreground">(không bắt buộc)</span>;
  return (
    <form
      className="flex flex-col gap-3.5"
      onSubmit={(e) => {
        e.preventDefault();
        onSubmit({ name: name.trim(), phone: phone.trim() });
      }}
    >
      <p className="text-sm">
        <b className="font-medium">{roomName}</b> · <span className="tabular-nums">{timeText}</span>
      </p>
      <ToggleGroup
        type="single"
        value={kind}
        onValueChange={(v) => v && onKind(v as "WALK_IN" | "BLOCK")}
        variant="outline"
        className="w-full"
        aria-label="Loại"
      >
        <ToggleGroupItem value="WALK_IN" className="flex-1 data-[state=on]:bg-accent data-[state=on]:text-accent-foreground">
          <UserCheck aria-hidden />
          Khách tại quán
        </ToggleGroupItem>
        <ToggleGroupItem value="BLOCK" className="flex-1 data-[state=on]:bg-accent data-[state=on]:text-accent-foreground">
          <Lock aria-hidden />
          Khóa giờ
        </ToggleGroupItem>
      </ToggleGroup>
      {kind === "WALK_IN" && (
        <>
          <FormField
            label={<>Tên khách {optional}</>}
            name="walkInName"
            autoComplete="off"
            maxLength={100}
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder="Anh Minh"
          />
          <FormField
            label={<>SĐT khách {optional}</>}
            name="walkInPhone"
            type="tel"
            inputMode="tel"
            value={phone}
            onChange={(e) => setPhone(e.target.value)}
            placeholder="0912345678"
          />
        </>
      )}
      <div className="flex gap-2 [&>*]:flex-1">
        <Button type="button" variant="outline" onClick={onClear} disabled={busy}>
          Bỏ chọn
        </Button>
        <Button type="submit" loading={busy}>
          <CalendarPlus aria-hidden />
          {kind === "BLOCK" ? "Khóa khung giờ" : "Ghi nhận khách"}
        </Button>
      </div>
    </form>
  );
}
