"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { FormMessage } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { Booking } from "@/lib/types/booking";
import { BOOKING_STATUS_LABEL, CANCEL_REASON_LABEL, formatMoney } from "@/lib/types/booking";
import { formatDateTime, formatTime } from "@/lib/types/pipeline";

const STATUS_CLASS: Record<Booking["status"], string> = {
  PENDING: "bg-amber-100 text-amber-900 dark:bg-amber-950 dark:text-amber-200",
  CONFIRMED: "bg-emerald-100 text-emerald-900 dark:bg-emerald-950 dark:text-emerald-200",
  CANCELLED: "bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-400",
  COMPLETED: "bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-400",
};

/** The customer's bookings: upcoming first, with cancel; refreshed when a notification arrives. */
export default function MyBookings() {
  const { authRequest } = useAuth();
  const [items, setItems] = useState<Booking[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [now, setNow] = useState(() => Date.now());
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<Booking[]>("/me/bookings")
        .then((r) => {
          if (cancelled) return;
          setItems(r);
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

  async function cancel(b: Booking) {
    if (!window.confirm(`Hủy đơn ${b.roomName} lúc ${formatTime(b.start)}?`)) return;
    setError(null);
    try {
      await authRequest(`/me/bookings/${b.id}/cancel`, { method: "POST" });
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Hủy đơn thất bại");
    }
    setReload((r) => r + 1);
  }

  if (!items) return error ? <FormMessage tone="error">{error}</FormMessage> : <p className="text-sm text-zinc-500">Đang tải…</p>;

  const active = (b: Booking) =>
    (b.status === "PENDING" && b.expiresAt != null && Date.parse(b.expiresAt) > now) ||
    (b.status === "CONFIRMED" && Date.parse(b.end) > now);
  const upcoming = items.filter(active).sort((a, b) => Date.parse(a.start) - Date.parse(b.start));
  const past = items.filter((b) => !active(b));

  return (
    <div className="flex flex-col gap-8">
      {error && <FormMessage tone="error">{error}</FormMessage>}
      <section className="flex flex-col gap-3" aria-labelledby="upcoming">
        <h2 id="upcoming" className="text-lg font-semibold">
          Sắp tới
        </h2>
        {upcoming.length === 0 ? (
          <p className="text-sm text-zinc-500">
            Chưa có đơn nào sắp tới. <Link href="/" className="underline">Tìm quán để đặt phòng</Link>
          </p>
        ) : (
          upcoming.map((b) => <BookingCard key={b.id} booking={b} now={now} onCancel={() => void cancel(b)} />)
        )}
      </section>
      {past.length > 0 && (
        <section className="flex flex-col gap-3" aria-labelledby="history">
          <h2 id="history" className="text-lg font-semibold">
            Đã qua và đã hủy
          </h2>
          {past.map((b) => (
            <BookingCard key={b.id} booking={b} now={now} />
          ))}
        </section>
      )}
    </div>
  );
}

function BookingCard({ booking: b, now, onCancel }: { booking: Booking; now: number; onCancel?: () => void }) {
  const waiting = b.status === "PENDING" && b.expiresAt != null && Date.parse(b.expiresAt) > now;
  const expiredHold = b.status === "PENDING" && !waiting;
  return (
    <article className="flex flex-col gap-2 rounded-xl border border-zinc-200 p-4 text-sm dark:border-zinc-800">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Link href={`/venues/${b.venueSlug}`} className="font-semibold hover:underline">
          {b.venueName}
        </Link>
        <span className={`rounded-full px-2 py-0.5 text-xs ${STATUS_CLASS[b.status]}`}>
          {expiredHold ? "Quá hạn xác nhận" : BOOKING_STATUS_LABEL[b.status]}
        </span>
      </div>
      <p>
        {b.roomName} ({b.roomType}) · {formatDateTime(b.start)}–{formatTime(b.end)} ·{" "}
        <span className="font-medium">{formatMoney(b.priceTotal)}</span>
      </p>
      {waiting && b.expiresAt && (
        <p className="text-amber-700 dark:text-amber-400">
          Quán sẽ xác nhận trước {formatTime(b.expiresAt)}; quá giờ này đơn tự hủy.
        </p>
      )}
      {b.cancelReason && <p className="text-zinc-500">{CANCEL_REASON_LABEL[b.cancelReason]}</p>}
      {onCancel && (
        <button type="button" onClick={onCancel} className="self-start text-red-600 underline dark:text-red-400">
          Hủy đơn
        </button>
      )}
    </article>
  );
}
