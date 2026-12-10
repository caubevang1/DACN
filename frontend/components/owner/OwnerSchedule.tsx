"use client";

import { CalendarX, ChevronLeft, ChevronRight, Lock, MousePointerClick, UserCheck } from "lucide-react";
import { useRouter, useSearchParams } from "next/navigation";
import { use, useEffect, useState } from "react";
import { toast } from "sonner";
import { DatePicker } from "@/components/common/DatePicker";
import { EmptyState } from "@/components/common/EmptyState";
import { Notice } from "@/components/common/Notice";
import { Button } from "@/components/ui/button";
import { Sheet, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Skeleton } from "@/components/ui/skeleton";
import { useMediaQuery } from "@/hooks/use-media-query";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { durationLabel, selectionMinutes, slotStart, type SlotSelection } from "@/lib/booking/slots";
import type { Booking, Schedule } from "@/lib/types/booking";
import { addDays, hanoiToday } from "@/lib/types/booking";
import { formatTime } from "@/lib/types/pipeline";
import { weekdayLong } from "@/lib/venue/format";
import ScheduleBoard, { BoardLegend, who } from "./ScheduleBoard";
import { BookingDetail, ManualForm } from "./ScheduleSide";
import { OWNER_VENUES_CHANGED } from "./useOwnedVenues";

const weekdayOf = (day: string) => new Date(`${day}T00:00:00Z`).getUTCDay() || 7;

/**
 * Owner's day: the timeline of every room, bookings waiting for confirmation, walk-ins and blocked slots
 * entered by selecting free time.
 */
export default function OwnerSchedule({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { authRequest } = useAuth();
  const router = useRouter();
  const search = useSearchParams();
  const today = hanoiToday();
  const day = search.get("date") ?? today;
  const wide = useMediaQuery("(min-width: 1280px)");

  const [data, setData] = useState<{ day: string; schedule: Schedule } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [selection, setSelection] = useState<SlotSelection | null>(null);
  const [kind, setKind] = useState<"WALK_IN" | "BLOCK">("WALK_IN");
  const [openedId, setOpenedId] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);
  const [now, setNow] = useState(0);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<Schedule>(`/owner/venues/${id}/schedule?date=${day}`)
        .then((s) => {
          if (cancelled) return;
          setData({ day, schedule: s });
          setError(null);
          setNow(Date.now());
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

  const schedule = data?.day === day ? data.schedule : null;
  const grid = schedule?.grid;
  const opened = schedule?.bookings.find((b) => b.id === openedId) ?? null;
  const waiting = (schedule?.bookings ?? []).filter((b) => b.status === "PENDING" && b.expiresAt != null && Date.parse(b.expiresAt) > now);
  // rooms booked in the same request as the opened booking, still waiting
  const together = opened?.requestId ? waiting.filter((b) => b.requestId === opened.requestId && b.id !== opened.id) : [];

  function goTo(d: string) {
    setSelection(null);
    setOpenedId(null);
    router.replace(`/owner/venues/${id}/schedule?date=${d}`);
  }

  async function act(path: string, body: unknown, done: string) {
    setBusy(true);
    try {
      await authRequest(`/owner/venues/${id}/${path}`, { method: "POST", body });
      toast.success(done);
      setSelection(null);
      window.dispatchEvent(new Event(OWNER_VENUES_CHANGED));
    } catch (err) {
      const field = err instanceof ApiError ? Object.values(err.fieldErrors)[0] : undefined;
      toast.error(field ?? (err instanceof ApiError ? err.message : "Thao tác thất bại"));
    } finally {
      setBusy(false);
      setReload((r) => r + 1);
    }
  }

  function select(s: SlotSelection | null) {
    setSelection(s);
    setOpenedId(null);
  }

  function open(b: Booking) {
    setOpenedId(b.id);
    setSelection(null);
  }

  function startManual(k: "WALK_IN" | "BLOCK") {
    setKind(k);
    if (!selection) toast.info("Kéo trên vùng trống của một phòng để chọn khung giờ.");
  }

  const selectedRoom = grid && selection ? grid.rooms.find((r) => r.id === selection.roomId) : undefined;
  const side = opened ? (
    <BookingDetail
      key={opened.id}
      booking={opened}
      together={together}
      now={now}
      busy={busy}
      onAction={(path, body, done) => void act(`bookings/${opened.id}/${path}`, body, done)}
    />
  ) : grid && selection && selectedRoom ? (
    <ManualForm
      key={`${selection.roomId}:${selection.from}:${selection.to}`}
      roomName={selectedRoom.name}
      timeText={`${formatTime(new Date(slotStart(grid, selection.from)).toISOString())} – ${formatTime(
        new Date(slotStart(grid, selection.to + 1)).toISOString(),
      )} (${durationLabel(selectionMinutes(selection))})`}
      kind={kind}
      onKind={setKind}
      busy={busy}
      onClear={() => setSelection(null)}
      onSubmit={(phone) =>
        void act(
          "bookings",
          {
            roomId: selection.roomId,
            start: new Date(slotStart(grid, selection.from)).toISOString(),
            minutes: selectionMinutes(selection),
            kind,
            contactPhone: kind === "WALK_IN" ? phone || null : null,
          },
          kind === "BLOCK" ? "Đã khóa khung giờ." : "Đã ghi nhận khách tại quán.",
        )
      }
    />
  ) : null;
  const sideTitle = opened ? "Chi tiết đơn" : "Thêm vào lịch";

  const [, month, date] = day.split("-").map(Number);

  return (
    <div className="flex gap-8 xl:items-start">
      <div className="flex min-w-0 flex-1 flex-col gap-5">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex flex-wrap items-center gap-2">
            <Button variant="outline" size="icon" className="size-10 rounded-full" onClick={() => goTo(addDays(day, -1))} aria-label="Ngày trước">
              <ChevronLeft aria-hidden />
            </Button>
            <h1 className="text-[22px] leading-8 font-semibold tracking-[-0.01em] tabular-nums md:text-[26px]">
              {weekdayLong(weekdayOf(day))}, {date} tháng {month}
            </h1>
            <Button variant="outline" size="icon" className="size-10 rounded-full" onClick={() => goTo(addDays(day, 1))} aria-label="Ngày sau">
              <ChevronRight aria-hidden />
            </Button>
            <DatePicker
              value={day}
              onChange={(d) => d && goTo(d)}
              format={() => "Chọn ngày"}
              className="ml-1 h-9 w-auto gap-2 rounded-full text-sm"
              aria-label="Chọn ngày"
            />
            {day !== today && (
              <Button variant="outline" className="h-9 rounded-full" onClick={() => goTo(today)}>
                Hôm nay
              </Button>
            )}
          </div>
          <div className="flex items-center gap-2">
            <Button variant="outline" className="rounded-full" onClick={() => startManual("BLOCK")}>
              <Lock aria-hidden />
              Khóa khung giờ
            </Button>
            <Button variant="tool" onClick={() => startManual("WALK_IN")}>
              <UserCheck aria-hidden />
              Ghi nhận khách
            </Button>
          </div>
        </div>

        {error && <Notice tone="danger">{error}</Notice>}

        {waiting.length > 0 && (
          <Notice
            tone="warning"
            title={`${waiting.length} đơn đang chờ bạn xác nhận`}
            action={
              <div className="flex flex-wrap gap-1.5">
                {waiting.map((b) => (
                  <Button key={b.id} variant="outline" size="sm" className="bg-card" onClick={() => open(b)}>
                    {b.roomName} · {formatTime(b.start)}
                  </Button>
                ))}
              </div>
            }
          >
            Khách đặt trực tuyến. Quá hạn giữ chỗ thì đơn tự hủy.
          </Notice>
        )}

        {!schedule && !error && <Skeleton className="h-96 w-full rounded-lg" aria-label="Đang tải lịch" />}
        {grid && !grid.open && (
          <EmptyState icon={CalendarX} title="Quán không mở cửa ngày này." description="Sửa giờ mở cửa ở mục “Quán”." className="rounded-card" />
        )}
        {grid && grid.open && grid.rooms.length === 0 && (
          <EmptyState
            icon={MousePointerClick}
            title="Chưa có phòng nào"
            description="Thêm phòng ở mục “Quán” để nhận đặt phòng."
            className="rounded-card"
          />
        )}
        {grid && grid.open && grid.rooms.length > 0 && schedule && (
          <div className="rounded-card border border-border-soft bg-card px-5 pt-3 pb-4">
            <ScheduleBoard
              grid={grid}
              bookings={schedule.bookings}
              selection={selection}
              onSelect={select}
              openedId={openedId}
              onOpen={open}
              now={day === today ? now : 0}
            />
            <div className="mt-2 flex flex-wrap items-center gap-x-5 gap-y-2 border-t border-divider pt-3.5">
              <BoardLegend />
              <span className="text-xs text-text-secondary xl:ml-auto">Kéo trên vùng trống để chọn giờ · cuộn ngang để xem thêm</span>
            </div>
          </div>
        )}
      </div>

      {wide ? (
        <aside className="sticky top-24 w-[360px] shrink-0 rounded-card border border-border-soft bg-card p-6 shadow-card">
          <h2 className="mb-2 text-sm text-text-secondary">{side ? sideTitle : "Chi tiết đơn"}</h2>
          <div>
            {side ?? (
              <p className="py-6 text-center text-sm text-text-secondary">
                Bấm vào một đơn trên lịch để xem chi tiết, hoặc kéo trên vùng trống để thêm khách.
              </p>
            )}
          </div>
        </aside>
      ) : (
        <Sheet
          open={side != null}
          onOpenChange={(o) => {
            if (!o) {
              setOpenedId(null);
              setSelection(null);
            }
          }}
        >
          <SheetContent side="bottom" className="max-h-[85dvh] gap-0 overflow-y-auto rounded-t-sheet">
            <SheetHeader className="border-b px-4 py-3">
              <SheetTitle>{opened ? `${sideTitle} · ${who(opened)}` : sideTitle}</SheetTitle>
            </SheetHeader>
            <div className="px-4 pt-2 pb-6">{side}</div>
          </SheetContent>
        </Sheet>
      )}
    </div>
  );
}
