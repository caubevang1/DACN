"use client";

import { LogIn } from "lucide-react";
import { BARE_INPUT, FieldCell, FieldGroup, FieldRow } from "@/components/common/FieldGroup";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { Button } from "@/components/ui/button";
import { durationLabel, SLOT_MINUTES } from "@/lib/booking/slots";
import type { Booking } from "@/lib/types/booking";
import { formatMoney } from "@/lib/types/booking";
import { bookingStatus } from "@/lib/ui/status";
import { cn } from "@/lib/utils";

/** One picked room, ready to show. */
export type PickedRoom = {
  roomId: number;
  /** "Phòng 1 (S)" */
  label: string;
  /** "19:00 – 21:00" */
  timeText: string;
  minutes: number;
  /** from the grid's hourly prices; the server's price is final */
  total: number;
};

type Props = {
  dayText: string;
  rooms: PickedRoom[];
  phone: string;
  onPhone: (phone: string) => void;
  /** group size, optional; shown to the venue */
  people: number | null;
  onPeople: (people: number | null) => void;
  signedIn: boolean;
  /** why booking is blocked (minimum duration), shown above the button */
  blocker: string | null;
  error: string | null;
  pending: boolean;
  onSubmit: () => void;
  /** the bookings just sent, shown instead of the form */
  sent: Booking[] | null;
  onAgain: () => void;
};

const MAX_PEOPLE = 50;

/**
 * "Tóm tắt đặt phòng": rooms, day, duration, estimate, contact and the booking button. A 400px card beside the
 * grid on wide screens, a sheet stuck to the bottom of the screen below lg.
 */
export function SummaryCard(props: Props) {
  return (
    <>
      <aside className="sticky top-[104px] hidden w-[400px] shrink-0 flex-col gap-2 rounded-card border border-border-soft bg-card p-7 shadow-[0_6px_20px_rgb(0_0_0/.06)] lg:flex">
        <h2 className="mb-2 border-b border-divider pb-3.5 text-xl font-semibold">Tóm tắt đặt phòng</h2>
        {props.sent ? <Sent {...props} sent={props.sent} /> : <Form {...props} />}
      </aside>
      <div className="fixed inset-x-0 bottom-0 z-30 flex max-h-[70dvh] flex-col gap-2.5 overflow-y-auto rounded-t-sheet border-t border-divider bg-card px-4 pt-3.5 pb-[max(1.125rem,env(safe-area-inset-bottom))] shadow-[0_-6px_20px_rgb(0_0_0/.08)] lg:hidden">
        {props.sent ? <Sent {...props} sent={props.sent} /> : <Form {...props} compact />}
      </div>
    </>
  );
}

function Row({ label, children, className }: { label: string; children: React.ReactNode; className?: string }) {
  return (
    <div className={cn("flex items-start justify-between gap-4 py-1.5 text-[15px]", className)}>
      <span className="shrink-0 text-text-secondary">{label}</span>
      <span className="text-right tabular-nums">{children}</span>
    </div>
  );
}

function Form({
  dayText,
  rooms,
  phone,
  onPhone,
  people,
  onPeople,
  signedIn,
  blocker,
  error,
  pending,
  onSubmit,
  compact,
}: Props & { compact?: boolean }) {
  const minutes = rooms.reduce((sum, r) => sum + r.minutes, 0);
  const total = rooms.reduce((sum, r) => sum + r.total, 0);
  const duration = `${minutes > 0 ? durationLabel(minutes) : "0 giờ"} (${minutes / SLOT_MINUTES} khung)`;

  const fields = signedIn && (
    <FieldGroup>
      <FieldRow columns={compact ? "1.6fr 1fr" : "1fr"}>
        <FieldCell
          label="Số điện thoại liên hệ *"
          className="[&>span:first-child]:font-medium [&>span:first-child]:normal-case [&>span:first-child]:text-muted-foreground"
        >
          <input
            name="contactPhone"
            type="tel"
            inputMode="tel"
            autoComplete="tel"
            required
            value={phone}
            onChange={(e) => onPhone(e.target.value)}
            placeholder="0912345678"
            className={cn(BARE_INPUT, "tabular-nums")}
          />
        </FieldCell>
        {compact && <PeopleCell people={people} onPeople={onPeople} />}
      </FieldRow>
      {!compact && (
        <FieldRow>
          <PeopleCell people={people} onPeople={onPeople} />
        </FieldRow>
      )}
    </FieldGroup>
  );

  return (
    <form
      className="flex flex-col"
      onSubmit={(e) => {
        e.preventDefault();
        onSubmit();
      }}
    >
      {compact ? (
        <div className="flex items-start justify-between gap-3 pb-2.5">
          <div className="flex min-w-0 flex-col gap-0.5 text-sm tabular-nums">
            {rooms.length === 0 ? (
              <b className="font-semibold">Chưa chọn phòng</b>
            ) : (
              rooms.map((r) => (
                <b key={r.roomId} className="truncate font-semibold">
                  {r.label} · {r.timeText.replace(" – ", "–")}
                </b>
              ))
            )}
            <span className="text-text-secondary">{duration}</span>
          </div>
          <div className="flex shrink-0 flex-col items-end">
            <span className="text-xs text-text-secondary">Tạm tính</span>
            <b className="text-xl font-semibold text-primary tabular-nums">{formatMoney(total)}</b>
          </div>
        </div>
      ) : (
        <>
          <Row label="Phòng:">
            {rooms.length === 0
              ? "Chưa chọn"
              : rooms.map((r) => (
                  <span key={r.roomId} className="block">
                    {r.label} · {r.timeText}
                  </span>
                ))}
          </Row>
          <Row label="Ngày:">{dayText}</Row>
          <Row label="Thời lượng:" className="border-b border-divider pb-3.5">
            {duration}
          </Row>
          <div className="flex items-center justify-between gap-4 pt-3.5 pb-1.5 text-[15px]">
            <span className="text-text-secondary">Tạm tính:</span>
            <b className="text-[26px] leading-8 font-semibold text-primary tabular-nums">{formatMoney(total)}</b>
          </div>
        </>
      )}

      <div className="flex flex-col gap-3 empty:hidden max-lg:gap-2.5 lg:mt-2.5">
        {fields}
        {blocker && <Notice tone="warning">{blocker}</Notice>}
        {error && <Notice tone="danger">{error}</Notice>}
      </div>
      {signedIn ? (
        <Button type="submit" size="lg" className="mt-3 w-full max-lg:mt-2.5" disabled={rooms.length === 0 || blocker != null} loading={pending}>
          Đặt phòng ngay
        </Button>
      ) : (
        <Button type="submit" variant="tool" size="lg" className="mt-3 w-full max-lg:mt-2.5" disabled={rooms.length === 0}>
          <LogIn aria-hidden />
          Đăng nhập để đặt
        </Button>
      )}
      {!compact && <span className="mt-1 text-center text-xs text-text-secondary">Chỗ được giữ 15 phút trong lúc chờ quán xác nhận</span>}
    </form>
  );
}

function PeopleCell({ people, onPeople }: { people: number | null; onPeople: (n: number | null) => void }) {
  return (
    <FieldCell
      label="Số người"
      className="[&>span:first-child]:font-medium [&>span:first-child]:normal-case [&>span:first-child]:text-muted-foreground"
    >
      <select
        value={people ?? ""}
        onChange={(e) => onPeople(e.target.value ? Number(e.target.value) : null)}
        className={cn(BARE_INPUT, "cursor-pointer")}
      >
        <option value="">Không ghi</option>
        {Array.from({ length: MAX_PEOPLE }, (_, i) => i + 1).map((n) => (
          <option key={n} value={n}>
            {n} người
          </option>
        ))}
      </select>
    </FieldCell>
  );
}

/** After "Đặt phòng ngay": the request is out, the venue holds the rooms for 15 minutes. */
function Sent({ sent: bookings, dayText, phone, onAgain }: Props & { sent: Booking[] }) {
  const total = bookings.reduce((sum, b) => sum + (b.priceTotal ?? 0), 0);
  return (
    <div className="flex flex-col gap-3 py-2" aria-live="polite">
      <StatusBadge status={bookingStatus(bookings[0])} className="self-start" />
      <p className="font-medium">
        Đã gửi yêu cầu đặt {bookings.map((b) => b.roomName).join(", ")} vào {dayText}, tổng {formatMoney(total)}.
      </p>
      <p className="text-sm text-text-secondary">Quán sẽ giữ chỗ tạm trong 15 phút và phản hồi qua số {phone}.</p>
      <Button type="button" variant="outline" className="w-full" onClick={onAgain}>
        Đặt thêm khung giờ khác
      </Button>
    </div>
  );
}
