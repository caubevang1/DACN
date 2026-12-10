"use client";

import { CalendarDays, ChevronDown, Store, TriangleAlert } from "lucide-react";
import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import { toast } from "sonner";
import { PillGroup } from "@/components/common/PillGroup";
import { StatusBadge } from "@/components/common/StatusBadge";
import { VenueThumb } from "@/components/common/VenueThumb";
import { Avatar } from "@/components/layout/UserMenu";
import { Button } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuRadioGroup, DropdownMenuRadioItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { canCheckIn, holdMinutesLeft, type Phase, phaseOf } from "@/lib/owner/bookingPhase";
import type { Booking } from "@/lib/types/booking";
import { formatMoney, hanoiToday } from "@/lib/types/booking";
import { type MyRequest, type OwnedVenue, REMOVAL_SCOPE_LABEL } from "@/lib/types/owner";
import { formatTime } from "@/lib/types/pipeline";
import { ownerVenueStatus, requestStatus } from "@/lib/ui/status";
import { cn } from "@/lib/utils";
import { formatDate } from "@/lib/venue/format";
import { OWNER_VENUES_CHANGED, useOwnedVenues } from "./useOwnedVenues";

const ALL = "all";

const PHASES: { value: Phase; label: string; empty: string }[] = [
  { value: "pending", label: "Chờ xác nhận", empty: "Không có đơn nào chờ bạn xác nhận." },
  { value: "upcoming", label: "Sắp tới", empty: "Chưa có đơn nào sắp tới hôm nay." },
  { value: "inVenue", label: "Đang ở quán", empty: "Chưa có khách nào đang ở quán." },
  { value: "done", label: "Đã xong hôm nay", empty: "Chưa có đơn nào xong hôm nay." },
];

/** The rooms of one request in one phase, shown and handled as one card. */
type Group = { key: string; first: Booking; rooms: Booking[]; phase: Phase };

/** Owner home: today's bookings of every venue by phase, the owner's venues, then claims and removal requests. */
export default function OwnerHome() {
  const { authRequest, user } = useAuth();
  const venues = useOwnedVenues();
  const [bookings, setBookings] = useState<Booking[] | null>(null);
  const [claims, setClaims] = useState<MyRequest[]>([]);
  const [removals, setRemovals] = useState<MyRequest[]>([]);
  const [venueId, setVenueId] = useState<string>(ALL);
  const [phase, setPhase] = useState<Phase>("pending");
  const [now, setNow] = useState(0);
  const [busy, setBusy] = useState<string | null>(null);
  const [reload, setReload] = useState(0);
  const owner = (venues?.length ?? 0) > 0;

  useEffect(() => {
    let cancelled = false;
    Promise.all([authRequest<MyRequest[]>("/me/claims"), authRequest<MyRequest[]>("/me/removal-requests")])
      .then(([c, r]) => {
        if (cancelled) return;
        setClaims(c);
        setRemovals(r);
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [authRequest]);

  useEffect(() => {
    if (!owner) return;
    let cancelled = false;
    const load = () =>
      authRequest<Booking[]>(`/owner/bookings?date=${hanoiToday()}`)
        .then((b) => {
          if (cancelled) return;
          setBookings(b);
          setNow(Date.now());
        })
        .catch(() => !cancelled && setBookings((b) => b ?? []));
    void load();
    const timer = setInterval(load, 30_000);
    window.addEventListener("notifications-changed", load);
    return () => {
      cancelled = true;
      clearInterval(timer);
      window.removeEventListener("notifications-changed", load);
    };
  }, [authRequest, owner, reload]);

  const groups = useMemo(() => groupBookings(bookings ?? [], now, venueId), [bookings, now, venueId]);
  const counts = Object.fromEntries(PHASES.map((p) => [p.value, groups.filter((g) => g.phase === p.value).length])) as Record<Phase, number>;
  const shown = groups.filter((g) => g.phase === phase);
  const current = venues?.find((v) => String(v.id) === venueId) ?? null;
  const calendarVenue = current ?? venues?.[0] ?? null;
  const awaiting = (venues ?? []).filter((v) => v.awaiting > 0);
  const totalAwaiting = awaiting.reduce((n, v) => n + v.awaiting, 0);

  async function act(g: Group, path: string, done: string) {
    setBusy(g.key + path);
    try {
      await authRequest(`/owner/venues/${g.first.venueId}/bookings/${g.first.id}/${path}`, { method: "POST" });
      toast.success(done);
      window.dispatchEvent(new Event(OWNER_VENUES_CHANGED));
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Thao tác thất bại");
    } finally {
      setBusy(null);
      setReload((r) => r + 1);
    }
  }

  return (
    <div className="flex flex-col gap-10 pt-2 pb-8 max-md:gap-8">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <h1 className="text-[28px] leading-[34px] font-semibold tracking-[-0.01em] md:text-[32px] md:leading-[38px]">
          Chào {user?.displayName ?? "bạn"}
        </h1>
        {venues && venues.length > 1 && (
          <DropdownMenu>
            <DropdownMenuTrigger asChild>
              <Button variant="outline" className="rounded-full">
                <Store aria-hidden />
                {current?.name ?? "Tất cả quán"}
                <ChevronDown aria-hidden />
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="min-w-64">
              <DropdownMenuRadioGroup value={venueId} onValueChange={setVenueId}>
                <DropdownMenuRadioItem value={ALL}>Tất cả quán</DropdownMenuRadioItem>
                {venues.map((v) => (
                  <DropdownMenuRadioItem key={v.id} value={String(v.id)}>
                    {v.name}
                  </DropdownMenuRadioItem>
                ))}
              </DropdownMenuRadioGroup>
            </DropdownMenuContent>
          </DropdownMenu>
        )}
      </div>

      {totalAwaiting > 0 && (
        <div className="flex flex-wrap items-center gap-4 rounded-card border border-warning-border bg-warning-soft px-6 py-5">
          <TriangleAlert className="size-6 shrink-0 text-amber-800" aria-hidden />
          <div className="flex min-w-0 flex-1 basis-60 flex-col">
            <b className="font-semibold">{totalAwaiting} thay đổi đang chờ bạn xác nhận</b>
            <span className="text-sm text-amber-900">AI đọc được thông tin mới từ bài đăng của {awaiting.map((v) => v.name).join(", ")}.</span>
          </div>
          <Button asChild variant="tool">
            <Link href={`/owner/venues/${awaiting[0].id}/confirm`}>Xem và xác nhận</Link>
          </Button>
        </div>
      )}

      {owner && (
        <section className="flex flex-col gap-5" aria-labelledby="owner-bookings">
          <h2 id="owner-bookings" className="text-[22px] leading-7 font-semibold">
            Đơn đặt của bạn
          </h2>
          <PillGroup
            value={phase}
            onChange={setPhase}
            label="Lọc đơn theo trạng thái"
            className="max-md:flex-nowrap max-md:overflow-x-auto"
            options={PHASES.map((p) => ({ value: p.value, label: `${p.label} (${counts[p.value]})` }))}
          />
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {bookings === null ? (
              <>
                <Skeleton className="h-[200px] rounded-card" />
                <Skeleton className="h-[200px] rounded-card" />
              </>
            ) : shown.length === 0 ? (
              <p className="flex min-h-[200px] items-center justify-center rounded-card border border-dashed border-border-input bg-muted/40 p-6 text-center text-sm text-text-secondary sm:col-span-2">
                {PHASES.find((p) => p.value === phase)?.empty}
              </p>
            ) : (
              shown.map((g) => <BookingTile key={g.key} group={g} now={now} busy={busy} onAct={act} />)
            )}
            {calendarVenue && (
              <Link
                href={`/owner/venues/${calendarVenue.id}/schedule`}
                className="flex min-h-[200px] flex-col items-center justify-center gap-2 rounded-card border border-border-soft bg-muted/40 p-6 text-center transition-colors hover:border-foreground"
              >
                <CalendarDays className="size-7" aria-hidden />
                <b className="font-semibold">Mở lịch đặt hôm nay</b>
                <span className="text-sm text-text-secondary">
                  {calendarVenue.name} · {calendarVenue.activeRooms} phòng · {calendarVenue.todayBookings} đơn
                </span>
              </Link>
            )}
          </div>
        </section>
      )}

      <section className="flex flex-col gap-5" aria-labelledby="owner-venues">
        <div className="flex items-center justify-between gap-3">
          <h2 id="owner-venues" className="text-[22px] leading-7 font-semibold">
            Quán của bạn
          </h2>
          <Link href="/owner/claim" className="text-sm font-semibold underline underline-offset-2">
            {owner ? "Nhận thêm quán" : "Gửi yêu cầu nhận quán"}
          </Link>
        </div>
        {venues === null ? (
          <div className="grid gap-6 sm:grid-cols-2 lg:grid-cols-3">
            <Skeleton className="aspect-video rounded-media" />
          </div>
        ) : venues.length === 0 ? (
          <div className="flex flex-col items-center gap-2 rounded-card border border-dashed border-border-input bg-muted/40 p-8 text-center">
            <Store className="size-7" aria-hidden />
            <b className="text-lg font-semibold">Bạn chưa quản lý quán nào</b>
            <span className="text-sm text-text-secondary">Tìm quán của bạn và gửi minh chứng, quản trị viên sẽ xem xét yêu cầu.</span>
            <Link href="/owner/claim" className="mt-1 font-semibold underline underline-offset-2">
              Gửi yêu cầu nhận quán
            </Link>
          </div>
        ) : (
          <div className="grid gap-6 sm:grid-cols-2 lg:grid-cols-3">
            {venues.map((v) => (
              <OwnedVenueTile key={v.id} venue={v} />
            ))}
          </div>
        )}
      </section>

      <section className="grid gap-10 md:grid-cols-2 md:gap-12">
        <RequestList title="Yêu cầu nhận quán" items={claims} empty="Chưa có yêu cầu nào." describe={(r) => r.venueName} />
        <RequestList
          title="Yêu cầu gỡ thông tin"
          items={removals}
          empty="Chưa có yêu cầu gỡ nào."
          describe={(r) => `${r.scope ? REMOVAL_SCOPE_LABEL[r.scope] : "Yêu cầu gỡ"} · ${r.venueName}`}
          action={
            <Link href="/owner/removal" className="text-sm font-semibold underline underline-offset-2">
              Gửi yêu cầu gỡ
            </Link>
          }
        />
      </section>
    </div>
  );
}

/** Today's bookings (blocked slots are not returned), one group per request and phase. */
function groupBookings(bookings: Booking[], now: number, venueId: string): Group[] {
  const map = new Map<string, Group>();
  for (const b of bookings) {
    if (venueId !== ALL && String(b.venueId) !== venueId) continue;
    const phase = phaseOf(b, now);
    if (!phase) continue;
    const key = `${b.requestId ?? `booking:${b.id}`}:${phase}`;
    const g = map.get(key);
    if (g) g.rooms.push(b);
    else map.set(key, { key, first: b, rooms: [b], phase });
  }
  return [...map.values()];
}

type TileProps = { group: Group; now: number; busy: string | null; onAct: (g: Group, path: string, done: string) => void };

function BookingTile({ group: g, now, busy, onAct }: TileProps) {
  const b = g.first;
  const name = b.customerName ?? (b.kind === "WALK_IN" ? "Khách tại quán" : "Khách");
  const total = g.rooms.reduce((n, r) => n + (r.priceTotal ?? 0), 0);
  const several = g.rooms.length > 1;
  const status =
    g.phase === "pending"
      ? { text: `Chờ xác nhận · còn ${holdMinutesLeft(b, now)} phút`, cls: "text-amber-700" }
      : g.phase === "inVenue"
        ? { text: "Đang ở quán", cls: "text-success" }
        : g.phase === "done"
          ? { text: "Đã xong", cls: "text-text-secondary" }
          : { text: "Đã xác nhận", cls: "text-foreground" };
  const checkIn = g.phase === "upcoming" && canCheckIn(b, now);

  return (
    <article className="flex flex-col overflow-hidden rounded-card border border-border-soft">
      <div className="flex flex-1 flex-col gap-1.5 p-5">
        <span className={cn("text-sm font-semibold", status.cls)}>{status.text}</span>
        <div className="flex justify-between gap-3">
          <div className="flex min-w-0 flex-col">
            <b className="truncate text-lg font-semibold">{name}</b>
            <span className="text-sm text-text-secondary tabular-nums">
              {g.rooms.map((r) => r.roomName).join(", ")}
              {b.partySize ? ` · ${b.partySize} người` : ""}
            </span>
            <span className="text-sm text-text-secondary tabular-nums">
              Hôm nay, {formatTime(b.start)} – {formatTime(b.end)}
            </span>
            <span className="truncate text-xs text-text-secondary">{b.venueName}</span>
          </div>
          <Avatar name={name} className="size-12 shrink-0 text-base" />
        </div>
        <span className="text-sm tabular-nums">
          {total > 0 && <b className="font-semibold">{formatMoney(total)}</b>}
          {total > 0 && b.contactPhone && " · "}
          {b.contactPhone && (
            <a href={`tel:${b.contactPhone.replace(/\s/g, "")}`} className="font-medium underline underline-offset-2">
              {b.contactPhone}
            </a>
          )}
        </span>
      </div>
      {(g.phase === "pending" || checkIn) && (
        <div className="flex items-center justify-between gap-3 border-t border-divider px-5 py-3">
          {g.phase === "pending" ? (
            <>
              <Button
                variant="link"
                className="h-auto px-0"
                disabled={busy != null}
                onClick={() => onAct(g, "reject-request", several ? `Đã từ chối ${g.rooms.length} phòng.` : "Đã từ chối đơn, khách sẽ được báo.")}
              >
                Từ chối
              </Button>
              <Button
                variant="tool"
                size="sm"
                loading={busy === g.key + "confirm-request"}
                disabled={busy != null}
                onClick={() => onAct(g, "confirm-request", several ? `Đã xác nhận ${g.rooms.length} phòng.` : "Đã xác nhận đơn, khách sẽ được báo.")}
              >
                {several ? `Xác nhận ${g.rooms.length} phòng` : "Xác nhận"}
              </Button>
            </>
          ) : (
            <>
              <span className="text-sm text-text-secondary">Khách đến rồi?</span>
              <Button
                variant="tool"
                size="sm"
                loading={busy === g.key + "check-in"}
                disabled={busy != null}
                onClick={() => onAct(g, "check-in", "Đã ghi nhận khách đến.")}
              >
                Khách đã đến
              </Button>
            </>
          )}
        </div>
      )}
    </article>
  );
}

function OwnedVenueTile({ venue: v }: { venue: OwnedVenue }) {
  const closed = v.status === "CLOSED";
  return (
    <Link
      href={`/owner/venues/${v.id}`}
      className="group flex flex-col gap-3 rounded-media outline-none focus-visible:ring-2 focus-visible:ring-ring"
    >
      <VenueThumb
        name={v.name}
        src={v.avatarUrl}
        muted={closed}
        className={cn("aspect-video w-full rounded-media text-4xl", v.status === "HIDDEN" && "opacity-60")}
      />
      <div className="flex flex-col gap-1">
        <b className={cn("font-semibold group-hover:underline", closed && "text-zinc-600")}>{v.name}</b>
        <StatusBadge status={ownerVenueStatus(v.status)} className="self-start" />
        {!closed && (
          <span className="text-[13px] text-text-secondary tabular-nums">
            {v.todayBookings} đơn hôm nay · {v.activeRooms}/{v.totalRooms} phòng nhận khách
            {v.awaiting > 0 && ` · ${v.awaiting} thay đổi chờ xác nhận`}
          </span>
        )}
      </div>
    </Link>
  );
}

type RequestListProps = {
  title: string;
  items: MyRequest[];
  empty: string;
  describe: (r: MyRequest) => string;
  action?: React.ReactNode;
};

function RequestList({ title, items, empty, describe, action }: RequestListProps) {
  return (
    <div className="flex flex-col">
      <div className="mb-2 flex items-center justify-between gap-3">
        <h2 className="text-lg font-semibold">{title}</h2>
        {action}
      </div>
      {items.length === 0 ? (
        <p className="py-3.5 text-sm text-text-secondary">{empty}</p>
      ) : (
        items.map((r) => (
          <div key={r.id} className="flex items-center justify-between gap-3 border-b border-divider py-3.5 last:border-0">
            <span className="flex min-w-0 flex-col">
              <span>
                {describe(r)} <span className="text-sm text-text-secondary tabular-nums">· {formatDate(r.createdAt).slice(0, 5)}</span>
              </span>
              {r.reviewNote && <span className="text-xs text-text-secondary">Ghi chú: {r.reviewNote}</span>}
            </span>
            <StatusBadge status={requestStatus(r.status)} className="shrink-0" />
          </div>
        ))
      )}
    </div>
  );
}
