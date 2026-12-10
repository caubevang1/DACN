"use client";

import { CalendarCheck, Clock, Globe, Heart, MapPin, Navigation, Phone, Share2, X, Zap } from "lucide-react";
import Link from "next/link";
import { useEffect, useState } from "react";
import { VenueThumb } from "@/components/common/VenueThumb";
import { Skeleton } from "@/components/ui/skeleton";
import EventList from "@/components/venue/EventList";
import PriceTabs from "@/components/venue/PriceTabs";
import { capacity, ruleWhen, RulePrice } from "@/components/venue/PriceTable";
import { apiRequest } from "@/lib/api/client";
import { freeStarts } from "@/lib/booking/slots";
import { useSavedVenue } from "@/lib/saved/SavedVenues";
import { sharePage } from "@/lib/share";
import { hanoiToday, type Availability } from "@/lib/types/booking";
import type { MergedVenue, VenueDetail, VenueSummary } from "@/lib/types/venue";
import { GOOGLE_DIRECTIONS, NO_HOURS_LABEL, formatDistance, formatVndRange, fullAddress, hanoiNow, hoursOfDay, openLine, openState } from "@/lib/venue/format";
import { cn } from "@/lib/utils";

type Props = {
  venue: VenueSummary;
  onClose: () => void;
  /** desktop panel (cover, tabs) or the shorter mobile sheet */
  variant: "panel" | "sheet";
  /** tab to open first (the nearby deals card opens "Ưu đãi") */
  initialTab?: Tab;
};

type Tab = "overview" | "prices" | "deals";
type Loaded = { slug: string; detail: VenueDetail | null; slots: string[] };

const SLOT_LIMIT = 8;
const EVENING = "17:00";

/** A venue picked on the map: actions, today's status and tonight's free times; the full page is one link away. */
export default function VenueQuickView({ venue, onClose, variant, initialTab = "overview" }: Props) {
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const [tab, setTab] = useState<Tab>(initialTab);
  const { saved, toggle } = useSavedVenue(venue.id, venue.name);
  const today = hanoiToday();

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    const from = Math.max(Date.now(), Date.parse(`${today}T${EVENING}:00+07:00`));
    Promise.all([
      apiRequest<VenueDetail | MergedVenue>(`/venues/${venue.slug}`, { signal }).catch(() => null),
      apiRequest<Availability>(`/venues/${venue.slug}/availability?date=${today}`, { signal }).catch(() => null),
    ]).then(([detail, grid]) => {
      if (signal.aborted) return;
      const d = detail && detail.status !== "MERGED" ? (detail as VenueDetail) : null;
      setLoaded({ slug: venue.slug, detail: d, slots: grid?.bookable ? freeStarts(grid, from, SLOT_LIMIT) : [] });
    });
    return () => controller.abort();
  }, [venue.slug, today]);

  const data = loaded?.slug === venue.slug ? loaded : null;
  const detail = data?.detail ?? null;
  const distance = formatDistance(venue.distanceM);
  const price = formatVndRange(venue.priceFrom, venue.priceTo);
  const line = openLine(venue, today);
  const state = openState(venue);
  const status =
    state === "UNKNOWN" ? (
      <span className="text-text-secondary">{NO_HOURS_LABEL}</span>
    ) : (
      <>
        <b className={cn("font-semibold", state === "OPEN" ? "text-success" : "text-destructive-foreground")}>{state === "OPEN" ? "Đang mở" : "Đang đóng"}</b>
        {line && (
          <span className="text-text-secondary">
            {" "}
            · {state === "OPEN" ? `Đóng cửa lúc ${line.replace("đến ", "")}` : line.replace("mở lúc", "Mở cửa lúc")}
          </span>
        )}
      </>
    );
  const page = `/venues/${venue.slug}`;
  const book = (from?: string) => `${page}/book${from ? `?date=${today}&from=${from}` : ""}`;
  const sheet = variant === "sheet";
  const deals = detail?.events.filter((e) => e.type === "PROMOTION") ?? [];

  const actions: {
    label: string;
    icon: typeof Phone;
    href?: string;
    onClick?: () => void;
    primary?: boolean;
    external?: boolean;
    pressed?: boolean;
    disabled?: boolean;
  }[] = [
    { label: "Đặt phòng", icon: CalendarCheck, href: book(), primary: true },
    {
      label: "Chỉ đường",
      icon: Navigation,
      href: venue.lat != null && venue.lng != null ? GOOGLE_DIRECTIONS(venue.lat, venue.lng) : undefined,
      external: true,
      disabled: venue.lat == null,
    },
    { label: saved ? "Đã lưu" : "Lưu", icon: Heart, onClick: toggle, pressed: saved },
    { label: "Gọi", icon: Phone, href: detail?.phone ? `tel:${detail.phone.replace(/\s/g, "")}` : undefined, disabled: !detail?.phone },
    { label: "Chia sẻ", icon: Share2, onClick: () => void sharePage(venue.name, page) },
  ];
  if (sheet) [actions[2], actions[3]] = [actions[3], actions[2]];

  return (
    <div className="flex flex-col">
      {!sheet && <VenueThumb name={venue.name} src={venue.avatarUrl} muted={state === "CLOSED"} className="h-[236px] rounded-none text-7xl" />}
      <div className={cn("flex flex-col gap-1.5", sheet ? "px-5 pt-2.5 pb-1" : "px-6 pt-5 pb-2")}>
        <div className="flex items-start justify-between gap-3">
          <h2 className={sheet ? "text-lg leading-6 font-semibold" : "text-[22px] leading-7 font-semibold tracking-[-.01em]"}>{venue.name}</h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Đóng chi tiết"
            className={cn(
              "flex shrink-0 cursor-pointer items-center justify-center rounded-full hover:bg-muted",
              sheet ? "size-[30px] bg-muted" : "size-8 border border-border-soft",
            )}
          >
            <X className="size-4" aria-hidden />
          </button>
        </div>
        <span className="text-sm text-text-secondary">
          {venue.chain ? `Chuỗi ${venue.chain.name}` : "Music box"}
          {distance && <span className="tabular-nums"> · {distance}</span>}
        </span>
        <span className="text-sm">{status}</span>
        <span className="text-sm tabular-nums">
          {price ? (
            <>
              <b className="font-semibold">{price}</b>
              <span className="text-text-secondary">/giờ</span>
            </>
          ) : (
            <span className="text-text-secondary">Chưa có bảng giá</span>
          )}
        </span>
      </div>

      <div className={cn("flex justify-between border-b border-divider", sheet ? "px-3 pt-3 pb-3.5" : "px-6 pt-3.5 pb-[18px]")}>
        {actions.map((a) => {
          const inner = (
            <>
              <span
                className={cn(
                  "flex items-center justify-center rounded-full border",
                  sheet ? "size-10" : "size-11",
                  a.primary ? "border-primary bg-primary text-primary-foreground" : "border-border-soft bg-card text-accent-foreground",
                  a.pressed && "border-primary",
                )}
              >
                <a.icon className={cn("size-5", a.pressed && "fill-primary text-primary")} aria-hidden />
              </span>
              {a.label}
            </>
          );
          const cls = cn(
            "flex flex-1 cursor-pointer flex-col items-center gap-1.5 font-medium focus-visible:outline-none [&:focus-visible>span]:ring-2 [&:focus-visible>span]:ring-foreground",
            sheet ? "text-[11px]" : "max-w-16 text-xs",
            a.disabled && "pointer-events-none opacity-40",
          );
          if (a.href && !a.disabled) {
            return a.external ? (
              <a key={a.label} href={a.href} target="_blank" rel="noopener noreferrer" className={cls}>
                {inner}
              </a>
            ) : a.href.startsWith("tel:") ? (
              <a key={a.label} href={a.href} className={cls}>
                {inner}
              </a>
            ) : (
              <Link key={a.label} href={a.href} className={cls}>
                {inner}
              </Link>
            );
          }
          return (
            <button key={a.label} type="button" onClick={a.onClick} disabled={a.disabled} aria-pressed={a.pressed} className={cls}>
              {inner}
            </button>
          );
        })}
      </div>

      {!sheet && (
        <>
          <div role="tablist" aria-label="Thông tin quán" className="flex gap-6 border-b border-divider px-6">
            {(
              [
                ["overview", "Tổng quan"],
                ["prices", "Bảng giá"],
                ["deals", "Ưu đãi"],
              ] as const
            ).map(([key, label]) => (
              <button
                key={key}
                type="button"
                role="tab"
                aria-selected={tab === key}
                onClick={() => setTab(key)}
                className={cn(
                  "-mb-px h-12 cursor-pointer border-b-2 px-1 text-sm",
                  tab === key
                    ? "border-primary font-semibold text-accent-foreground"
                    : "border-transparent font-medium text-muted-foreground hover:text-foreground",
                )}
              >
                {label}
                {key === "deals" && deals.length > 0 && <span className="ml-1 tabular-nums">({deals.length})</span>}
              </button>
            ))}
          </div>
          <div role="tabpanel" className="py-2">
            {!data ? (
              <div className="flex flex-col gap-3 px-6 py-3">
                <Skeleton className="h-5 w-3/4" />
                <Skeleton className="h-5 w-1/2" />
                <Skeleton className="h-5 w-2/3" />
              </div>
            ) : tab === "overview" ? (
              <Overview venue={venue} detail={detail} status={status} />
            ) : tab === "prices" ? (
              <div className="px-6 py-3">
                {detail?.priceList ? (
                  <PriceTabs
                    compact
                    groups={detail.priceList.groups.map((g) => ({
                      id: g.roomTypeId,
                      name: g.roomType,
                      capacity: capacity(g),
                      rows: g.rules.map((r, j) => ({ key: j, when: ruleWhen(r), price: <RulePrice rule={r} /> })),
                    }))}
                  />
                ) : (
                  <p className="text-sm text-text-secondary">Chưa có bảng giá đã xác minh. Gọi quán hoặc xem fanpage để biết giá.</p>
                )}
              </div>
            ) : (
              <div className="px-6 py-3">
                {deals.length > 0 ? (
                  <EventList events={deals} layout="stack" />
                ) : (
                  <p className="text-sm text-text-secondary">Quán chưa có ưu đãi nào đang chạy.</p>
                )}
              </div>
            )}
          </div>
        </>
      )}

      <div className={cn("flex flex-col gap-3", sheet ? "px-5 pt-3 pb-4" : "border-t border-divider px-6 pt-3 pb-5")}>
        <b className={sheet ? "text-sm font-semibold" : "font-semibold"}>Còn trống tối nay</b>
        {!data ? (
          <div className="flex gap-2">
            {Array.from({ length: 4 }, (_, i) => (
              <Skeleton key={i} className="h-10 w-16 rounded-[10px]" />
            ))}
          </div>
        ) : data.slots.length > 0 ? (
          <div className={cn("flex gap-2", sheet ? "overflow-x-auto [scrollbar-width:none]" : "flex-wrap")}>
            {data.slots.map((t) => (
              <Link
                key={t}
                href={book(t)}
                className={cn(
                  "inline-flex shrink-0 items-center rounded-[10px] border border-violet-200 bg-accent font-semibold text-accent-foreground tabular-nums hover:border-primary",
                  sheet ? "h-9 px-3 text-[13px]" : "h-10 px-3.5 text-sm",
                )}
              >
                {t}
              </Link>
            ))}
          </div>
        ) : (
          <p className="text-sm text-text-secondary">Tối nay không còn khung trống đặt online. Thử ngày khác trên trang đặt phòng.</p>
        )}
        <Link href={page} className="mt-1 self-start text-sm font-semibold underline underline-offset-2 hover:text-primary">
          Xem trang quán đầy đủ
        </Link>
      </div>
    </div>
  );
}

function Overview({ venue, detail, status }: { venue: VenueSummary; detail: VenueDetail | null; status: React.ReactNode }) {
  const { weekday } = hanoiNow();
  const rows: { icon: typeof Phone; body: React.ReactNode }[] = [];
  const address = fullAddress(venue);
  if (address) rows.push({ icon: MapPin, body: address });
  rows.push({
    icon: Clock,
    body: (
      <span className="flex flex-col">
        <span>{status}</span>
        {detail && detail.openingHours.length > 0 && (
          <span className="text-sm text-text-secondary tabular-nums">Hôm nay {hoursOfDay(detail.openingHours, weekday)}</span>
        )}
      </span>
    ),
  });
  if (detail?.phone)
    rows.push({
      icon: Phone,
      body: (
        <a href={`tel:${detail.phone.replace(/\s/g, "")}`} className="tabular-nums hover:underline">
          {detail.phone}
        </a>
      ),
    });
  if (detail?.fanpageUrl)
    rows.push({
      icon: Globe,
      body: (
        <a
          href={detail.fanpageUrl}
          target="_blank"
          rel="noopener noreferrer nofollow"
          className="font-medium underline underline-offset-2 hover:text-primary"
        >
          Fanpage của quán
        </a>
      ),
    });
  if (detail?.onlineBooking) rows.push({ icon: Zap, body: "Nhận đặt online · quán xác nhận đơn của bạn" });
  return (
    <ul className="flex flex-col">
      {rows.map((r, i) => (
        <li key={i} className="flex items-start gap-4 px-6 py-3.5 text-[15px]">
          <r.icon className="mt-0.5 size-5 shrink-0 text-primary" aria-hidden />
          {r.body}
        </li>
      ))}
    </ul>
  );
}
