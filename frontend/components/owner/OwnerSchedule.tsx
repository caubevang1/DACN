"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { use, useEffect, useState } from "react";
import { FormMessage } from "@/components/auth/FormField";
import BookingGrid, { type GridSelection } from "@/components/booking/BookingGrid";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { Booking, Schedule } from "@/lib/types/booking";
import { BOOKING_STATUS_LABEL, KIND_LABEL, addDays, dayLabel, formatMoney, hanoiToday } from "@/lib/types/booking";
import { formatTime } from "@/lib/types/pipeline";

const btn = "rounded-lg px-3 py-1.5 text-sm font-medium disabled:opacity-50";
const primary = `${btn} bg-zinc-900 text-white hover:bg-zinc-700 dark:bg-zinc-100 dark:text-zinc-900`;
const outline = `${btn} border border-zinc-300 dark:border-zinc-700`;

/**
 * Owner's daily schedule: bookings waiting for confirmation, the room x hour grid with every booking,
 * walk-ins and blocked slots entered by selecting free cells.
 */
export default function OwnerSchedule({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { authRequest } = useAuth();
  const router = useRouter();
  const search = useSearchParams();
  const day = search.get("date") ?? hanoiToday();
  const [data, setData] = useState<Schedule | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [selection, setSelection] = useState<GridSelection | null>(null);
  const [opened, setOpened] = useState<Booking | null>(null);
  const [busy, setBusy] = useState(false);
  const [now, setNow] = useState(() => Date.now());
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<Schedule>(`/owner/venues/${id}/schedule?date=${day}`)
        .then((s) => {
          if (cancelled) return;
          setData(s);
          setNow(Date.now());
          setOpened((o) => (o ? (s.bookings.find((b) => b.id === o.id) ?? null) : null));
        })
        .catch((err) => !cancelled && setError(err instanceof ApiError ? err.message : "Không tải được lịch đặt"));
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
  }, [authRequest, id, day, reload]);

  function goTo(d: string) {
    setSelection(null);
    setOpened(null);
    setData(null);
    router.replace(`/owner/venues/${id}/schedule?date=${d}`);
  }

  async function act(path: string, body: unknown, done: string) {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await authRequest(`/owner/venues/${id}/${path}`, { method: "POST", body });
      setNotice(done);
      setSelection(null);
    } catch (err) {
      const field = err instanceof ApiError ? Object.values(err.fieldErrors)[0] : undefined;
      setError(field ?? (err instanceof ApiError ? err.message : "Thao tác thất bại"));
    } finally {
      setBusy(false);
      setReload((r) => r + 1);
    }
  }

  const waiting = (data?.bookings ?? []).filter(
    (b) => b.status === "PENDING" && b.expiresAt != null && Date.parse(b.expiresAt) > now,
  );

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-wrap items-center gap-2">
        <button type="button" className={outline} onClick={() => goTo(addDays(day, -1))} aria-label="Ngày trước">
          ←
        </button>
        <input
          type="date"
          value={day}
          onChange={(e) => e.target.value && goTo(e.target.value)}
          className="rounded-lg border border-zinc-300 bg-transparent px-3 py-1.5 text-sm dark:border-zinc-700"
          aria-label="Chọn ngày"
        />
        <button type="button" className={outline} onClick={() => goTo(addDays(day, 1))} aria-label="Ngày sau">
          →
        </button>
        <span className="text-sm text-zinc-500">{dayLabel(day)}</span>
        {day !== hanoiToday() && (
          <button type="button" className="text-sm underline" onClick={() => goTo(hanoiToday())}>
            Hôm nay
          </button>
        )}
      </div>

      {error && <FormMessage tone="error">{error}</FormMessage>}
      {notice && <FormMessage tone="success">{notice}</FormMessage>}

      {waiting.length > 0 && (
        <section className="flex flex-col gap-3" aria-labelledby="waiting">
          <h2 id="waiting" className="text-lg font-semibold">
            Chờ xác nhận ({waiting.length})
          </h2>
          {waiting.map((b) => (
            <article
              key={b.id}
              className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-300 bg-amber-50 p-4 text-sm dark:border-amber-900 dark:bg-amber-950/40"
            >
              <div>
                <p className="font-medium">
                  {b.roomName} · {formatTime(b.start)}–{formatTime(b.end)} · {formatMoney(b.priceTotal)}
                </p>
                <p>
                  {b.customerName}
                  {b.contactPhone && (
                    <>
                      {" – "}
                      <a href={`tel:${b.contactPhone}`} className="underline">
                        {b.contactPhone}
                      </a>
                    </>
                  )}
                </p>
                <p className="text-amber-800 dark:text-amber-300">
                  Còn {Math.max(1, Math.round((Date.parse(b.expiresAt!) - now) / 60000))} phút trước khi đơn tự hủy
                </p>
              </div>
              <div className="flex gap-2">
                <button type="button" disabled={busy} className={primary}
                  onClick={() => void act(`bookings/${b.id}/confirm`, undefined, "Đã xác nhận đơn, khách sẽ được báo.")}>
                  Xác nhận
                </button>
                <button type="button" disabled={busy} className={outline}
                  onClick={() => void act(`bookings/${b.id}/reject`, undefined, "Đã từ chối đơn, khách sẽ được báo.")}>
                  Từ chối
                </button>
              </div>
            </article>
          ))}
        </section>
      )}

      {!data && !error && <p className="text-sm text-zinc-500">Đang tải lịch…</p>}
      {data && !data.grid.open && <p className="text-sm text-zinc-500">Quán không mở cửa ngày này.</p>}
      {data && data.grid.open && (
        <BookingGrid
          grid={data.grid}
          bookings={data.bookings}
          selection={selection}
          onSelect={(s) => {
            setSelection(s);
            setOpened(null);
          }}
          onBookingClick={(b) => {
            setOpened(b);
            setSelection(null);
          }}
        />
      )}
      {data && data.grid.rooms.length === 0 && (
        <p className="text-sm text-zinc-500">Chưa có phòng nào. Thêm phòng ở tab “Thông tin và bảng giá”.</p>
      )}

      {data && selection && (
        <ManualForm
          key={`${selection.roomId}:${selection.from}:${selection.to}`}
          schedule={data}
          selection={selection}
          busy={busy}
          onSubmit={(kind, phone) => {
            const start = data.grid.columns[selection.from];
            const minutes = (selection.to - selection.from + 1) * 60;
            void act("bookings", { roomId: selection.roomId, start, minutes, kind, contactPhone: phone || null },
              kind === "BLOCK" ? "Đã khóa khung giờ." : "Đã ghi nhận khách tại quán.");
          }}
          onClose={() => setSelection(null)}
        />
      )}

      {opened && (
        <BookingDetail
          booking={opened}
          now={now}
          busy={busy}
          onAction={(path, body, done) => void act(`bookings/${opened.id}/${path}`, body, done)}
          onClose={() => setOpened(null)}
        />
      )}
    </div>
  );
}

function ManualForm({
  schedule,
  selection,
  busy,
  onSubmit,
  onClose,
}: {
  schedule: Schedule;
  selection: GridSelection;
  busy: boolean;
  onSubmit: (kind: "WALK_IN" | "BLOCK", phone: string) => void;
  onClose: () => void;
}) {
  const [kind, setKind] = useState<"WALK_IN" | "BLOCK">("WALK_IN");
  const [phone, setPhone] = useState("");
  const room = schedule.grid.rooms.find((r) => r.id === selection.roomId);
  const start = schedule.grid.columns[selection.from];
  const end = new Date(Date.parse(start) + (selection.to - selection.from + 1) * 3_600_000).toISOString();
  return (
    <section className="flex flex-col gap-3 rounded-xl border border-violet-300 p-4 text-sm dark:border-violet-800" aria-label="Thêm vào lịch">
      <p className="font-medium">
        {room?.name} · {formatTime(start)}–{formatTime(end)}
      </p>
      <div className="flex flex-wrap gap-4">
        {(["WALK_IN", "BLOCK"] as const).map((k) => (
          <label key={k} className="flex items-center gap-2">
            <input type="radio" name="kind" checked={kind === k} onChange={() => setKind(k)} />
            {KIND_LABEL[k]}
          </label>
        ))}
      </div>
      {kind === "WALK_IN" && (
        <input
          type="tel"
          value={phone}
          onChange={(e) => setPhone(e.target.value)}
          placeholder="SĐT khách (không bắt buộc)"
          className="max-w-xs rounded-lg border border-zinc-300 bg-transparent px-3 py-1.5 dark:border-zinc-700"
        />
      )}
      <div className="flex gap-2">
        <button type="button" disabled={busy} className={primary} onClick={() => onSubmit(kind, phone.trim())}>
          {kind === "BLOCK" ? "Khóa khung giờ" : "Ghi nhận khách"}
        </button>
        <button type="button" className={outline} onClick={onClose}>
          Bỏ chọn
        </button>
      </div>
    </section>
  );
}

function BookingDetail({
  booking: b,
  now,
  busy,
  onAction,
  onClose,
}: {
  booking: Booking;
  now: number;
  busy: boolean;
  onAction: (path: string, body: unknown, done: string) => void;
  onClose: () => void;
}) {
  const [extend, setExtend] = useState(60);
  const pending = b.status === "PENDING" && b.expiresAt != null && Date.parse(b.expiresAt) > now;
  const live = b.status === "CONFIRMED" && Date.parse(b.end) > now;
  return (
    <section className="flex flex-col gap-3 rounded-xl border border-zinc-200 p-4 text-sm dark:border-zinc-800" aria-label="Chi tiết đơn">
      <div className="flex items-start justify-between gap-2">
        <div>
          <p className="font-semibold">
            {b.roomName} ({b.roomType}) · {formatTime(b.start)}–{formatTime(b.end)}
          </p>
          <p className="text-zinc-500">
            {KIND_LABEL[b.kind]} · {BOOKING_STATUS_LABEL[b.status]}
          </p>
        </div>
        <button type="button" onClick={onClose} className="text-zinc-500" aria-label="Đóng">
          ✕
        </button>
      </div>
      <dl className="grid grid-cols-[max-content_1fr] gap-x-6 gap-y-1">
        {b.customerName && (
          <>
            <dt className="text-zinc-500">Khách</dt>
            <dd>{b.customerName}</dd>
          </>
        )}
        {b.contactPhone && (
          <>
            <dt className="text-zinc-500">Điện thoại</dt>
            <dd>
              <a href={`tel:${b.contactPhone}`} className="underline">
                {b.contactPhone}
              </a>
            </dd>
          </>
        )}
        <dt className="text-zinc-500">Tiền phòng</dt>
        <dd>
          {formatMoney(b.priceTotal)}
          {b.priceDetail.length > 1 &&
            ` (${b.priceDetail.map((l) => `${l.from}–${l.to}: ${formatMoney(l.pricePerHour)}/giờ`).join("; ")})`}
        </dd>
      </dl>
      <div className="flex flex-wrap items-center gap-2">
        {pending && (
          <>
            <button type="button" disabled={busy} className={primary}
              onClick={() => onAction("confirm", undefined, "Đã xác nhận đơn, khách sẽ được báo.")}>
              Xác nhận
            </button>
            <button type="button" disabled={busy} className={outline}
              onClick={() => onAction("reject", undefined, "Đã từ chối đơn, khách sẽ được báo.")}>
              Từ chối
            </button>
          </>
        )}
        {(pending || live) && (
          <span className="flex items-center gap-2">
            <select
              value={extend}
              onChange={(e) => setExtend(Number(e.target.value))}
              className="rounded-lg border border-zinc-300 bg-transparent px-2 py-1.5 dark:border-zinc-700"
              aria-label="Thời gian gia hạn"
            >
              {[30, 60, 90, 120].map((m) => (
                <option key={m} value={m}>
                  +{m} phút
                </option>
              ))}
            </select>
            <button type="button" disabled={busy} className={outline}
              onClick={() => onAction("extend", { minutes: extend }, `Đã gia hạn thêm ${extend} phút.`)}>
              Gia hạn
            </button>
          </span>
        )}
        {live && (
          <button
            type="button"
            disabled={busy}
            className={`${outline} text-red-600 dark:text-red-400`}
            onClick={() => {
              if (window.confirm("Hủy đơn này? Khách sẽ được báo.")) onAction("cancel", undefined, "Đã hủy đơn.");
            }}
          >
            {b.kind === "ONLINE" ? "Hủy đơn" : "Xóa khỏi lịch"}
          </button>
        )}
      </div>
    </section>
  );
}
