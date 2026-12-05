"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { use, useEffect, useState } from "react";
import { FormMessage, SubmitButton } from "@/components/auth/FormField";
import BookingGrid, { type GridSelection } from "@/components/booking/BookingGrid";
import { ApiError, apiRequest } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { Availability, Booking, Quote } from "@/lib/types/booking";
import { addDays, dayLabel, formatMoney, hanoiToday } from "@/lib/types/booking";
import { formatTime } from "@/lib/types/pipeline";

const DAYS_AHEAD = 14;

/** Customer booking in three steps: day, room and hours on the grid, confirmation. */
export default function BookingPanel({ params }: { params: Promise<{ slug: string }> }) {
  const { slug } = use(params);
  const { user, authRequest } = useAuth();
  const router = useRouter();
  const [day, setDay] = useState(hanoiToday);
  const [grid, setGrid] = useState<Availability | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selection, setSelection] = useState<GridSelection | null>(null);
  const [quote, setQuote] = useState<Quote | null>(null);
  const [phone, setPhone] = useState("");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [created, setCreated] = useState<Booking | null>(null);

  const [reload, setReload] = useState(0);

  useEffect(() => {
    const ctrl = new AbortController();
    apiRequest<Availability>(`/venues/${slug}/availability?date=${day}`, { signal: ctrl.signal })
      .then((data) => {
        setGrid(data);
        setLoadError(null);
      })
      .catch((err) => {
        if (!ctrl.signal.aborted) setLoadError(err instanceof ApiError ? err.message : "Không tải được lịch trống");
      });
    return () => ctrl.abort();
  }, [slug, day, reload]);

  const load = () => setReload((r) => r + 1);

  function pickDay(d: string) {
    setDay(d);
    setGrid(null);
    setSelection(null);
    setQuote(null);
    setError(null);
  }

  function select(next: GridSelection | null) {
    setSelection(next);
    setQuote(null);
    setError(null);
    setCreated(null);
  }

  const room = grid && selection ? grid.rooms.find((r) => r.id === selection.roomId) : undefined;
  const start = grid && selection ? grid.columns[selection.from] : null;
  const minutes = selection ? (selection.to - selection.from + 1) * 60 : 0;
  const end = start ? new Date(Date.parse(start) + minutes * 60 * 1000).toISOString() : null;
  const estimate =
    room && selection
      ? room.cells.slice(selection.from, selection.to + 1).reduce((sum, c) => sum + (c.pricePerHour ?? 0), 0)
      : 0;
  const tooShort = grid != null && selection != null && minutes < grid.minBookingMinutes;

  async function review() {
    if (!user) {
      router.push(`/login?next=${encodeURIComponent(`/venues/${slug}/book`)}`);
      return;
    }
    if (!selection || !start) return;
    setError(null);
    try {
      const q = await apiRequest<Quote>(
        `/venues/${slug}/quote?roomId=${selection.roomId}&start=${encodeURIComponent(start)}&minutes=${minutes}`,
      );
      setQuote(q);
      setPhone((p) => p || user.phone || "");
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Không tính được giá");
    }
  }

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!selection || !start) return;
    setPending(true);
    setError(null);
    try {
      const booking = await authRequest<Booking>("/bookings", {
        method: "POST",
        body: { roomId: selection.roomId, start, minutes, contactPhone: phone.trim() || null },
      });
      setCreated(booking);
      setSelection(null);
      setQuote(null);
      load();
    } catch (err) {
      if (err instanceof ApiError && err.code === "SLOT_TAKEN") {
        setSelection(null);
        setQuote(null);
        load();
      }
      const field = err instanceof ApiError ? Object.values(err.fieldErrors)[0] : undefined;
      setError(field ?? (err instanceof ApiError ? err.message : "Đặt phòng thất bại"));
    } finally {
      setPending(false);
    }
  }

  const today = hanoiToday();
  const days = Array.from({ length: DAYS_AHEAD }, (_, i) => addDays(today, i));

  return (
    <div className="flex flex-col gap-6">
      {grid && <h1 className="text-2xl font-bold tracking-tight">Đặt phòng · {grid.venueName}</h1>}

      <section className="flex flex-col gap-2" aria-labelledby="step-day">
        <h2 id="step-day" className="text-sm font-semibold text-zinc-500">
          1. Chọn ngày
        </h2>
        <div className="flex gap-2 overflow-x-auto pb-1">
          {days.map((d) => (
            <button
              key={d}
              type="button"
              onClick={() => pickDay(d)}
              aria-pressed={d === day}
              className={`shrink-0 rounded-lg border px-3 py-1.5 text-sm ${
                d === day
                  ? "border-zinc-900 bg-zinc-900 text-white dark:border-zinc-100 dark:bg-zinc-100 dark:text-zinc-900"
                  : "border-zinc-300 dark:border-zinc-700"
              }`}
            >
              {d === today ? "Hôm nay" : dayLabel(d)}
            </button>
          ))}
        </div>
      </section>

      <section className="flex flex-col gap-2" aria-labelledby="step-grid">
        <div className="flex items-baseline justify-between gap-4">
          <h2 id="step-grid" className="text-sm font-semibold text-zinc-500">
            2. Chọn phòng và giờ (bấm các ô liền nhau trên cùng một hàng)
          </h2>
          <button type="button" onClick={load} className="text-xs text-zinc-500 underline">
            Tải lại
          </button>
        </div>
        {loadError && <FormMessage tone="error">{loadError}</FormMessage>}
        {!grid && !loadError && <p className="text-sm text-zinc-500">Đang tải lịch trống…</p>}
        {grid && !grid.bookable && grid.reason && (
          <p className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-900 dark:border-amber-900 dark:bg-amber-950/40 dark:text-amber-200">
            {grid.reason}
          </p>
        )}
        {grid && !grid.open && <p className="text-sm text-zinc-500">Quán không mở cửa ngày này.</p>}
        {grid && grid.open && grid.rooms.length > 0 && (
          <BookingGrid grid={grid} selection={selection} onSelect={grid.bookable ? select : undefined} />
        )}
      </section>

      {created && (
        <FormMessage tone="success">
          Đã gửi đơn {created.roomName}, {formatTime(created.start)}–{formatTime(created.end)} ({formatMoney(created.priceTotal)}).
          Quán sẽ xác nhận trong 15 phút, bạn sẽ nhận được thông báo.{" "}
          <Link href="/booking" className="font-medium underline">
            Xem đơn của tôi
          </Link>
        </FormMessage>
      )}

      {/* SLOT_TAKEN clears the selection, so its message is shown here instead of in the confirm step */}
      {error && !selection && <FormMessage tone="error">{error}</FormMessage>}

      {selection && room && start && end && (
        <section
          className="flex flex-col gap-4 rounded-xl border border-zinc-200 p-5 dark:border-zinc-800"
          aria-labelledby="step-confirm"
        >
          <h2 id="step-confirm" className="text-sm font-semibold text-zinc-500">
            3. Xác nhận
          </h2>
          <dl className="grid grid-cols-[max-content_1fr] gap-x-6 gap-y-1.5 text-sm">
            <dt className="text-zinc-500">Phòng</dt>
            <dd className="font-medium">
              {room.name} · {room.roomType} ({room.minCapacity}–{room.maxCapacity} người)
            </dd>
            <dt className="text-zinc-500">Thời gian</dt>
            <dd>
              {dayLabel(day)}, {formatTime(start)}–{formatTime(end)} ({minutes / 60} giờ)
            </dd>
            <dt className="text-zinc-500">{quote ? "Tổng tiền" : "Tạm tính"}</dt>
            <dd className="font-semibold">{formatMoney(quote ? quote.total : estimate)}</dd>
          </dl>
          {quote && quote.lines.length > 1 && (
            <ul className="text-xs text-zinc-600 dark:text-zinc-400">
              {quote.lines.map((l) => (
                <li key={l.from}>
                  {l.from}–{l.to}: {formatMoney(l.pricePerHour)}/giờ → {formatMoney(l.amount)}
                </li>
              ))}
            </ul>
          )}
          {tooShort && (
            <p className="text-sm text-amber-700 dark:text-amber-400">
              Quán nhận đặt tối thiểu {grid?.minBookingMinutes} phút, hãy chọn thêm giờ.
            </p>
          )}
          {error && <FormMessage tone="error">{error}</FormMessage>}

          {!quote ? (
            <button
              type="button"
              disabled={tooShort}
              onClick={() => void review()}
              className="self-start rounded-lg bg-zinc-900 px-4 py-2 text-sm font-semibold text-white hover:bg-zinc-700 disabled:opacity-50 dark:bg-zinc-100 dark:text-zinc-900"
            >
              {user ? "Tiếp tục" : "Đăng nhập để đặt"}
            </button>
          ) : (
            <form onSubmit={submit} className="flex flex-col gap-3">
              <label className="flex flex-col gap-1.5 text-sm">
                <span className="font-medium">Số điện thoại liên hệ</span>
                <input
                  name="contactPhone"
                  type="tel"
                  required
                  value={phone}
                  onChange={(e) => setPhone(e.target.value)}
                  placeholder="0912345678"
                  className="max-w-xs rounded-lg border border-zinc-300 bg-transparent px-3 py-2 dark:border-zinc-700"
                />
                <span className="text-xs text-zinc-500">Chỉ chủ quán này thấy số điện thoại của bạn.</span>
              </label>
              <p className="text-xs text-zinc-500">
                Quán giữ chỗ 15 phút để xác nhận. Quá thời gian đơn tự hủy. Mỗi tài khoản có tối đa 2 đơn chờ cùng lúc.
              </p>
              <SubmitButton pending={pending}>Đặt phòng</SubmitButton>
            </form>
          )}
        </section>
      )}
    </div>
  );
}
