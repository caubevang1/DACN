"use client";

import { Clock } from "lucide-react";
import Link from "next/link";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { PillGroup } from "@/components/common/PillGroup";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { VenueThumb } from "@/components/common/VenueThumb";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { Booking } from "@/lib/types/booking";
import { CANCEL_REASON_LABEL, formatMoney, hanoiToday } from "@/lib/types/booking";
import { formatTime } from "@/lib/types/pipeline";
import { bookingStatus } from "@/lib/ui/status";
import { cn } from "@/lib/utils";
import { TIME_ZONE, formatDate, weekdayLong } from "@/lib/venue/format";
import CancelBookingDialog from "./CancelBookingDialog";

const dayOf = (iso: string) => new Date(iso).toLocaleDateString("en-CA", { timeZone: TIME_ZONE });
const weekdayOf = (day: string) => new Date(`${day}T00:00:00Z`).getUTCDay() || 7;
const hours = (b: Booking) => `${formatTime(b.start)} – ${formatTime(b.end)}`;

/** "20:00–22:00 hôm nay" or "20:00–22:00 thứ Bảy 12/12". */
function when(b: Booking): string {
  const day = dayOf(b.start);
  const time = `${formatTime(b.start)}–${formatTime(b.end)}`;
  return day === hanoiToday() ? `${time} hôm nay` : `${time} ${weekdayLong(weekdayOf(day)).toLowerCase()} ${formatDate(day).slice(0, 5)}`;
}

const tel = (phone: string) => `tel:${phone.replace(/\s/g, "")}`;

type Tab = "upcoming" | "past";

/** The customer's bookings: upcoming ones as big cards with cancel, the rest in a grid; refreshed on notifications. */
export default function MyBookings() {
  const { authRequest } = useAuth();
  const [items, setItems] = useState<Booking[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [now, setNow] = useState(() => Date.now());
  const [reload, setReload] = useState(0);
  const [cancelling, setCancelling] = useState<Booking | null>(null);
  const [pending, setPending] = useState(false);
  const [tab, setTab] = useState<Tab>("upcoming");

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<Booking[]>("/me/bookings")
        .then((r) => {
          if (cancelled) return;
          setItems(r);
          setError(null);
          setNow(Date.now());
        })
        .catch((err) => !cancelled && setError(err instanceof ApiError ? err.message : "Không tải được danh sách đơn"));
    void load();
    const timer = setInterval(load, 30_000);
    window.addEventListener("notifications-changed", load);
    window.addEventListener("focus", load);
    return () => {
      cancelled = true;
      clearInterval(timer);
      window.removeEventListener("notifications-changed", load);
      window.removeEventListener("focus", load);
    };
  }, [authRequest, reload]);

  async function cancel(reason: string) {
    if (!cancelling) return;
    setPending(true);
    try {
      await authRequest(`/me/bookings/${cancelling.id}/cancel`, { method: "POST", body: { reason: reason || null } });
      toast.success("Đã hủy đơn. Quán đã nhận được thông báo.");
      setCancelling(null);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Hủy đơn thất bại");
    } finally {
      setPending(false);
      setReload((r) => r + 1);
    }
  }

  if (!items) {
    if (error) return <Notice tone="danger">{error}</Notice>;
    return (
      <div className="grid gap-6 md:grid-cols-2" role="status" aria-label="Đang tải đơn">
        <Skeleton className="h-60 rounded-[20px]" />
        <Skeleton className="h-60 rounded-[20px]" />
      </div>
    );
  }

  if (items.length === 0) {
    return (
      <section className="flex flex-col items-start gap-6 rounded-card border border-dashed border-border-soft bg-background p-7 md:flex-row md:items-center">
        <div className="flex flex-1 flex-col gap-1.5">
          <h2 className="text-lg font-semibold">Chưa có đơn nào… cho đến bây giờ</h2>
          <p className="text-text-secondary">Tìm một quán gần bạn, chọn giờ và đặt phòng trong vài phút.</p>
        </div>
        <Button asChild variant="tool" size="lg">
          <Link href="/">Bắt đầu tìm quán</Link>
        </Button>
      </section>
    );
  }

  const active = (b: Booking) =>
    (b.status === "PENDING" && b.expiresAt != null && Date.parse(b.expiresAt) > now) || (b.status === "CONFIRMED" && Date.parse(b.end) > now);
  const upcoming = items.filter(active).sort((a, b) => Date.parse(a.start) - Date.parse(b.start));
  const past = items.filter((b) => !active(b));
  // rooms per request, for "đặt cùng 2 phòng"
  const roomsOf = new Map<string, number>();
  for (const b of items) if (b.requestId) roomsOf.set(b.requestId, (roomsOf.get(b.requestId) ?? 0) + 1);
  const together = (b: Booking) => (b.requestId ? (roomsOf.get(b.requestId) ?? 1) : 1);

  return (
    <div className="flex flex-col gap-10 max-md:gap-4">
      <PillGroup<Tab>
        label="Loại đơn"
        size="sm"
        value={tab}
        onChange={setTab}
        className="md:hidden"
        options={[
          { value: "upcoming", label: `Sắp tới (${upcoming.length})` },
          { value: "past", label: "Đã qua và đã hủy" },
        ]}
      />
      {error && <Notice tone="danger">{error}</Notice>}

      <section aria-labelledby="upcoming" className={cn("flex flex-col gap-5", tab !== "upcoming" && "max-md:hidden")}>
        <h2 id="upcoming" className="text-[22px] leading-7 font-semibold max-md:sr-only">
          Sắp tới
        </h2>
        {upcoming.length === 0 ? (
          <p className="text-text-secondary">
            Chưa có đơn nào sắp tới.{" "}
            <Link href="/" className="font-semibold text-foreground underline underline-offset-2">
              Tìm quán để đặt phòng
            </Link>
          </p>
        ) : (
          <div className="grid grid-cols-1 gap-6 max-md:gap-4 xl:grid-cols-2">
            {upcoming.map((b) => (
              <TripCard key={b.id} booking={b} rooms={together(b)} now={now} onCancel={() => setCancelling(b)} />
            ))}
          </div>
        )}
      </section>

      {past.length > 0 && (
        <section aria-labelledby="history" className={cn("flex flex-col gap-5", tab !== "past" && "max-md:hidden")}>
          <h2 id="history" className="text-[22px] leading-7 font-semibold max-md:sr-only">
            Đã qua và đã hủy
          </h2>
          <ul className="grid grid-cols-1 gap-x-8 gap-y-6 sm:grid-cols-2 lg:grid-cols-3">
            {past.map((b) => (
              <PastItem key={b.id} booking={b} now={now} />
            ))}
          </ul>
        </section>
      )}
      {past.length === 0 && tab === "past" && <p className="text-text-secondary md:hidden">Chưa có đơn nào đã qua.</p>}

      <CancelBookingDialog
        booking={cancelling}
        when={cancelling ? when(cancelling) : ""}
        pending={pending}
        onClose={() => setCancelling(null)}
        onConfirm={(reason) => void cancel(reason)}
      />
    </div>
  );
}

type CardProps = {
  booking: Booking;
  /** rooms booked in the same request, this one included */
  rooms: number;
  now: number;
  onCancel: () => void;
};

/** An upcoming booking: status, venue, room and group, the date column, then what happens next. */
function TripCard({ booking: b, rooms, now, onCancel }: CardProps) {
  const waiting = b.status === "PENDING" && b.expiresAt != null;
  const minutesLeft = waiting ? Math.max(0, Math.ceil((Date.parse(b.expiresAt!) - now) / 60_000)) : 0;
  const day = dayOf(b.start);
  const detail = [b.roomName, b.partySize ? `${b.partySize} người` : null, rooms > 1 ? `đặt cùng ${rooms} phòng` : null].filter(Boolean).join(" · ");
  return (
    <article className="flex overflow-hidden rounded-[20px] border border-border-soft shadow-[0_6px_20px_rgb(0_0_0/.06)] max-md:flex-col-reverse max-md:rounded-card">
      <div className="flex min-w-0 flex-1 flex-col">
        <div className="flex flex-1 flex-col gap-1.5 p-6 max-md:gap-1 max-md:p-4">
          <StatusBadge status={bookingStatus(b, now)} className="self-start" />
          <Link href={`/venues/${b.venueSlug}`} className="mt-1.5 text-lg leading-6 font-semibold hover:underline max-md:text-base">
            {b.venueName}
          </Link>
          <span className="text-sm text-text-secondary">{detail}</span>
          <span className="text-sm text-text-secondary tabular-nums md:hidden">{when(b)}</span>
          {b.priceTotal != null && <b className="text-sm font-semibold tabular-nums md:hidden">{formatMoney(b.priceTotal)}</b>}
        </div>
        <div className="flex border-t border-divider max-md:hidden">
          <div className="flex min-w-[110px] flex-col items-center justify-center gap-0.5 border-r border-divider px-6 py-3">
            <span className="text-xs text-text-secondary">Tháng {Number(day.slice(5, 7))}</span>
            <b className="text-[28px] leading-8 font-semibold tabular-nums">{Number(day.slice(8, 10))}</b>
            <span className="text-xs text-text-secondary">{weekdayLong(weekdayOf(day))}</span>
          </div>
          <div className="flex min-w-0 flex-1 flex-col justify-center gap-0.5 px-5 py-4">
            <b className="font-semibold tabular-nums">{hours(b)}</b>
            <span className="truncate text-sm text-text-secondary tabular-nums">
              {[formatMoney(b.priceTotal), b.venueAddress].filter(Boolean).join(" · ")}
            </span>
          </div>
        </div>
        <div
          className={cn(
            "flex flex-wrap items-center justify-between gap-3 border-t px-5 py-3 max-md:px-4",
            waiting ? "border-warning-border bg-warning-soft" : "border-divider",
          )}
        >
          {waiting ? (
            <span className="flex items-center gap-1.5 text-sm text-amber-900">
              <Clock className="size-4" aria-hidden />
              Giữ chỗ đến <b className="tabular-nums">{formatTime(b.expiresAt!)}</b>
              <span className="max-md:hidden">· còn {minutesLeft} phút</span>
            </span>
          ) : (
            <span className="text-sm text-text-secondary">
              Hủy được đến {formatTime(b.start)} ngày {formatDate(day).slice(0, 5)}
            </span>
          )}
          <div className="flex items-center gap-4 text-sm font-semibold">
            {b.venuePhone && !waiting && (
              <a href={tel(b.venuePhone)} className="underline underline-offset-2 hover:text-primary">
                Gọi quán
              </a>
            )}
            <button type="button" onClick={onCancel} className="cursor-pointer underline underline-offset-2 hover:text-destructive">
              Hủy đơn
            </button>
          </div>
        </div>
      </div>
      <VenueThumb
        name={b.venueName}
        src={b.venueAvatarUrl}
        className="w-[200px] shrink-0 rounded-none text-5xl max-md:h-[120px] max-md:w-full max-md:text-4xl"
      />
    </article>
  );
}

/** A past, cancelled or expired booking: picture, venue, day and price, status. */
function PastItem({ booking: b, now }: { booking: Booking; now: number }) {
  const cancelled = b.status === "CANCELLED";
  const day = dayOf(b.start);
  return (
    <li>
      <Link href={`/venues/${b.venueSlug}`} className="group flex items-center gap-3.5">
        <VenueThumb name={b.venueName} src={b.venueAvatarUrl} muted className="size-[72px] rounded-xl text-xl" />
        <div className="flex min-w-0 flex-col gap-0.5">
          <b className="truncate text-[15px] font-semibold group-hover:underline">{b.venueName}</b>
          <span className={cn("text-sm text-text-secondary tabular-nums", cancelled && "[&>s]:line-through")}>
            {formatDate(day).slice(0, 5)} · {formatTime(b.start)}–{formatTime(b.end)}
            {b.priceTotal != null && (
              <>
                {" · "}
                {cancelled ? <s>{formatMoney(b.priceTotal)}</s> : formatMoney(b.priceTotal)}
              </>
            )}
          </span>
          <span className="flex flex-wrap items-center gap-2">
            <StatusBadge status={bookingStatus(b, now)} />
            {b.cancelReason && b.cancelReason !== "CUSTOMER_CANCELLED" && b.cancelReason !== "EXPIRED" && (
              <span className="text-xs text-muted-foreground">{CANCEL_REASON_LABEL[b.cancelReason]}</span>
            )}
          </span>
        </div>
      </Link>
    </li>
  );
}
