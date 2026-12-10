"use client";

import { CalendarX, ChevronLeft } from "lucide-react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { use, useEffect, useRef, useState } from "react";
import { EmptyState } from "@/components/common/EmptyState";
import { Notice } from "@/components/common/Notice";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiError, apiRequest } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { roomLabel, roomSizes } from "@/lib/booking/sizes";
import { MAX_ROOMS, SLOT_MINUTES, durationLabel, estimate, freeRoom, selectionMinutes, slotAt, slotStart, type SlotSelection } from "@/lib/booking/slots";
import type { Availability, Booking } from "@/lib/types/booking";
import { addDays, dayLabel, hanoiToday } from "@/lib/types/booking";
import { formatTime } from "@/lib/types/pipeline";
import type { VenueDetail } from "@/lib/types/venue";
import { formatDate, weekdayLong } from "@/lib/venue/format";
import { SummaryCard, type PickedRoom } from "./BookingSummary";
import DayStrip from "./DayStrip";
import SlotGrid, { SlotLegend } from "./SlotGrid";

const DAYS_AHEAD = 14;

/** 1 = Monday … 7 = Sunday, for a plain YYYY-MM-DD day. */
const weekdayOf = (day: string) => new Date(`${day}T00:00:00Z`).getUTCDay() || 7;
const dayText = (day: string) => `${weekdayLong(weekdayOf(day))}, ${formatDate(day)}`;
const timeOf = (ms: number) => formatTime(new Date(ms).toISOString());

/**
 * Customer booking on one page: a day, then one time range per room on the grid; the summary beside it lists
 * the rooms and sends them as one request.
 */
export default function BookingPanel({ params }: { params: Promise<{ slug: string }> }) {
  const { slug } = use(params);
  const { user, authRequest } = useAuth();
  const router = useRouter();
  const today = hanoiToday();
  const asked = useSearchParams();
  const askedDay = asked.get("date");
  const lastDay = addDays(today, DAYS_AHEAD - 1);

  const [venue, setVenue] = useState<VenueDetail | null>(null);
  const [day, setDay] = useState(askedDay && askedDay >= today && askedDay <= lastDay ? askedDay : today);
  const [people, setPeople] = useState<number | null>(null);
  // a start time in the link is put on the grid once, when that day's grid arrives
  const prefill = useRef(asked.get("from") ? day : null);
  const [grid, setGrid] = useState<{ day: string; data: Availability } | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [reload, setReload] = useState(0);
  const [selections, setSelections] = useState<SlotSelection[]>([]);
  // null until edited: the account's phone is the default
  const [phone, setPhone] = useState<string | null>(null);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [sent, setSent] = useState<Booking[] | null>(null);
  const [taken, setTaken] = useState<string | null>(null);

  useEffect(() => {
    const ctrl = new AbortController();
    apiRequest<VenueDetail>(`/venues/${slug}`, { signal: ctrl.signal })
      .then(setVenue)
      .catch(() => {});
    return () => ctrl.abort();
  }, [slug]);

  useEffect(() => {
    const ctrl = new AbortController();
    apiRequest<Availability>(`/venues/${slug}/availability?date=${day}`, { signal: ctrl.signal })
      .then((data) => {
        setGrid({ day, data });
        setLoadError(null);
        if (prefill.current === day) {
          prefill.current = null;
          const pick = askedSelection(data, asked.get("from") ?? "");
          if (pick) setSelections([pick]);
        }
      })
      .catch((err) => {
        if (!ctrl.signal.aborted) setLoadError(err instanceof ApiError ? err.message : "Không tải được lịch trống");
      });
    return () => ctrl.abort();
    // asked only matters for the first grid
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [slug, day, reload]);

  const contactPhone = phone ?? user?.phone ?? "";
  const current = grid?.day === day ? grid.data : null;
  const sizes = roomSizes(current?.rooms ?? []);

  // picked rooms in grid order
  const picked: PickedRoom[] = current
    ? current.rooms.flatMap((room) => {
        const s = selections.find((x) => x.roomId === room.id);
        if (!s) return [];
        const start = slotStart(current, s.from);
        const minutes = selectionMinutes(s);
        return [
          {
            roomId: room.id,
            label: roomLabel(room, sizes),
            timeText: `${timeOf(start)} – ${timeOf(start + minutes * 60_000)}`,
            minutes,
            total: estimate(room, s),
          },
        ];
      })
    : [];
  const short = current ? picked.find((p) => p.minutes < current.minBookingMinutes) : undefined;
  const blocker = short && current ? `${short.label}: quán nhận đặt tối thiểu ${durationLabel(current.minBookingMinutes)}, hãy chọn thêm giờ.` : null;

  function pickDay(d: string) {
    setDay(d);
    setSelections([]);
    setError(null);
  }

  function select(next: SlotSelection[]) {
    if (next.length > MAX_ROOMS) {
      setError(`Mỗi lần đặt tối đa ${MAX_ROOMS} phòng.`);
      return;
    }
    setSelections(next);
    setError(null);
    setTaken(null);
    setSent(null);
  }

  async function submit() {
    if (!user) {
      router.push(`/login?next=${encodeURIComponent(`/venues/${slug}/book?${asked}`)}`);
      return;
    }
    if (!current || selections.length === 0) return;
    setPending(true);
    setError(null);
    try {
      const items = selections.map((s) => ({
        roomId: s.roomId,
        start: new Date(slotStart(current, s.from)).toISOString(),
        minutes: selectionMinutes(s),
      }));
      const bookings = await authRequest<Booking[]>("/bookings", {
        method: "POST",
        body: { items, contactPhone: contactPhone.trim() || null, partySize: people },
      });
      setSent(bookings);
      setSelections([]);
      setReload((r) => r + 1);
    } catch (err) {
      if (err instanceof ApiError && err.code === "SLOT_TAKEN") {
        // the grid reloads and shows the slot as taken
        setSelections([]);
        setReload((r) => r + 1);
        setTaken(err.message);
        return;
      }
      const field = err instanceof ApiError ? Object.values(err.fieldErrors)[0] : undefined;
      setError(field ?? (err instanceof ApiError ? err.message : "Đặt phòng thất bại"));
    } finally {
      setPending(false);
    }
  }

  const venueName = venue?.name ?? current?.venueName;
  const closedWeekdays = new Set(
    venue && venue.openingHours.length > 0 ? [1, 2, 3, 4, 5, 6, 7].filter((d) => !venue.openingHours.some((h) => h.weekday === d)) : [],
  );

  return (
    <div className="flex flex-col pb-56 lg:pb-0">
      {/* mobile: the page's own top bar */}
      <header className="sticky top-0 z-30 -mx-4 flex h-14 items-center gap-1 border-b border-divider bg-card px-2 md:hidden">
        <Link href={`/venues/${slug}`} aria-label="Quay lại" className="flex size-10 items-center justify-center rounded-full hover:bg-muted">
          <ChevronLeft className="size-5" aria-hidden />
        </Link>
        <div className="flex min-w-0 flex-col">
          <b className="font-semibold">Đặt phòng</b>
          {venueName && <span className="truncate text-xs text-text-secondary">{venueName}</span>}
        </div>
      </header>

      <div className="hidden flex-col gap-2 pb-6 md:flex">
        <Link href={`/venues/${slug}`} className="flex w-fit items-center gap-1.5 text-[15px] text-text-secondary hover:text-foreground">
          <ChevronLeft className="size-4" aria-hidden />
          {venueName ?? "Thông tin quán"}
        </Link>
        <h1 className="text-[34px] leading-[42px] font-semibold tracking-[-.01em]">Đặt phòng</h1>
      </div>

      <div className="flex items-start gap-8">
        <section className="flex min-w-0 flex-1 flex-col gap-5 max-md:gap-3 max-md:pt-3 md:rounded-card md:border md:border-border-soft md:bg-card md:p-6">
          <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 max-md:hidden">
            <h2 className="text-base font-semibold">1. Chọn ngày đặt phòng</h2>
            <span className="text-sm text-text-secondary">Bấm chọn các ô 30 phút liên tiếp, có thể chọn nhiều phòng</span>
          </div>
          <DayStrip today={today} value={day} onChange={pickDay} lastDay={lastDay} isClosed={(d) => closedWeekdays.has(weekdayOf(d))} />
          <p className="text-xs text-text-secondary md:hidden">Bấm các ô 30 phút liên tiếp, có thể chọn nhiều phòng. Vuốt ngang để xem thêm giờ.</p>

          <div className="space-y-3 empty:hidden">
            {taken && (
              <Notice tone="danger" title="Khung giờ vừa có người đặt">
                {taken} Lịch đã được tải lại.
              </Notice>
            )}
            {loadError && (
              <Notice
                tone="danger"
                title="Không tải được lịch trống"
                action={
                  <Button variant="outline" size="sm" onClick={() => setReload((r) => r + 1)}>
                    Thử lại
                  </Button>
                }
              >
                {loadError}
              </Notice>
            )}
            {current && !current.bookable && current.reason && <Notice tone="warning">{current.reason}</Notice>}
          </div>

          {!current && !loadError && <Skeleton className="h-72 w-full rounded-[14px]" aria-label="Đang tải lịch trống" />}
          {current && !current.open && (
            <EmptyState
              icon={CalendarX}
              title="Quán không mở cửa ngày này."
              description={`${dayText(day)} quán nghỉ. Chọn một ngày khác để xem giờ trống.`}
              action={
                day !== today && (
                  <Button variant="outline" size="sm" onClick={() => pickDay(today)}>
                    Về hôm nay
                  </Button>
                )
              }
              className="rounded-[14px] border py-16"
            />
          )}
          {current && current.open && current.rooms.length > 0 && (
            <>
              <SlotGrid grid={current} sizes={sizes} selections={selections} onChange={current.bookable ? select : undefined} />
              <SlotLegend sizes={sizes} />
            </>
          )}
        </section>

        <SummaryCard
          dayText={day === today ? `Hôm nay · ${dayLabel(day)}` : dayLabel(day)}
          rooms={picked}
          phone={contactPhone}
          onPhone={setPhone}
          people={people}
          onPeople={setPeople}
          signedIn={user != null}
          blocker={blocker}
          error={error}
          pending={pending}
          onSubmit={() => void submit()}
          sent={sent}
          onAgain={() => setSent(null)}
        />
      </div>
    </div>
  );
}

/** The start time asked for by the link (?from=19:00), in the smallest room free then. Null when nothing fits. */
function askedSelection(grid: Availability, from: string): SlotSelection | null {
  const at = slotAt(grid, from);
  if (at == null || !grid.bookable) return null;
  const length = Math.max(Math.ceil(grid.minBookingMinutes / SLOT_MINUTES), 2);
  const types = [...new Map(grid.rooms.map((r) => [r.roomTypeId, r])).values()].sort((a, b) => a.maxCapacity - b.maxCapacity);
  for (const t of types) {
    const pick = freeRoom(grid, t.roomTypeId, at, length);
    if (pick) return pick;
  }
  return null;
}
