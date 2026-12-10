import { BadgeCheck, BedDouble, CalendarCheck, Moon, Phone, PhoneCall } from "lucide-react";
import type { Metadata } from "next";
import Link from "next/link";
import { notFound, permanentRedirect } from "next/navigation";
import { Suspense } from "react";
import { Loading } from "@/components/common/Loading";
import { Notice } from "@/components/common/Notice";
import { VenueThumb } from "@/components/common/VenueThumb";
import { LazyLocationMap } from "@/components/map/lazy";
import { Button } from "@/components/ui/button";
import BookingBar from "@/components/venue/BookingBar";
import EventList from "@/components/venue/EventList";
import OpenStatus from "@/components/venue/OpenStatus";
import OpeningHoursCard from "@/components/venue/OpeningHoursCard";
import PriceTable from "@/components/venue/PriceTable";
import { CoverButtons, VenueActions } from "@/components/venue/VenueActions";
import VenueMosaic from "@/components/venue/VenueMosaic";
import { getVenue } from "@/lib/api/server";
import type { VenueDetail } from "@/lib/types/venue";
import { cn } from "@/lib/utils";
import { GOOGLE_DIRECTIONS, PRICE_ORIGIN_LABEL, formatDate, formatDays, fullAddress, hhmm, lowestPrice } from "@/lib/venue/format";

export async function generateMetadata({ params }: PageProps<"/venues/[slug]">): Promise<Metadata> {
  const { slug } = await params;
  const venue = await getVenue(slug);
  if (!venue || venue.status === "MERGED") return { title: "Music Box Hà Nội" };
  return {
    title: `${venue.name} · Music Box Hà Nội`,
    description: [venue.address, venue.priceList ? "Bảng giá có nguồn và ngày xác nhận" : null].filter(Boolean).join(" · "),
  };
}

export default function VenuePage({ params }: PageProps<"/venues/[slug]">) {
  return (
    <main className="mx-auto flex w-full max-w-[1120px] flex-1 flex-col md:px-12 md:pt-6 md:pb-16">
      <Suspense fallback={<Loading className="px-5" label="Đang tải thông tin quán…" />}>
        <VenueContent params={params} />
      </Suspense>
    </main>
  );
}

async function VenueContent({ params }: { params: PageProps<"/venues/[slug]">["params"] }) {
  const { slug } = await params;
  const venue = await getVenue(slug);
  if (!venue) notFound();
  if (venue.status === "MERGED") permanentRedirect(`/venues/${venue.redirectTo}`);
  return <VenueView venue={venue} />;
}

const tel = (phone: string) => `tel:${phone.replace(/\s/g, "")}`;
const H2 = "text-[22px] leading-7 font-semibold max-md:text-lg max-md:leading-6";
const SECTION = "flex flex-col gap-5 border-b border-divider py-8 max-md:gap-3 max-md:py-5";

function VenueView({ venue }: { venue: VenueDetail }) {
  const closed = venue.status === "CLOSED";
  const canBook = !closed && venue.onlineBooking && venue.priceList != null;
  const from = venue.priceList ? lowestPrice(venue.priceList.groups) : null;
  const ref = { id: venue.id, slug: venue.slug, name: venue.name };

  return (
    <>
      {/* mobile: cover picture under its own buttons, the page slides over it */}
      <div className="relative md:hidden">
        <VenueThumb name={venue.name} src={venue.avatarUrl} muted={closed} className="h-[260px] w-full rounded-none text-[80px]" />
        <CoverButtons {...ref} />
      </div>

      {/* bottom space for BookingBar, shown up to lg */}
      <div className={cn("relative -mt-5 rounded-t-sheet bg-card px-6 pt-5 pb-32 md:mt-0 md:rounded-none md:p-0", canBook && "md:max-lg:pb-16")}>
        <header className="flex flex-col gap-2 max-md:border-b max-md:border-divider max-md:pb-5 md:mb-5">
          <h1 className="text-2xl leading-8 font-semibold tracking-[-.01em] md:text-[28px] md:leading-[34px]">{venue.name}</h1>
          <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
            <div className="flex flex-wrap items-center gap-2 text-sm max-md:flex-col max-md:items-start max-md:gap-1.5">
              <OpenStatus hours={venue.openingHours} closed={closed} long className="max-md:order-last" />
              {venue.address && (
                <>
                  <span className="text-muted-foreground max-md:hidden">·</span>
                  <a
                    href="#location"
                    className="font-semibold underline underline-offset-2 max-md:font-normal max-md:text-text-secondary max-md:no-underline"
                  >
                    {venue.address}
                  </a>
                </>
              )}
              {venue.chain && (
                <>
                  <span className="text-muted-foreground max-md:hidden">·</span>
                  <Link href={`/chains/${venue.chain.slug}`} className="font-semibold underline underline-offset-2">
                    Chuỗi {venue.chain.name}
                    {venue.chain.activeVenues > 1 && ` · ${venue.chain.activeVenues} cơ sở`}
                  </Link>
                </>
              )}
            </div>
            <div className="max-md:hidden">
              <VenueActions {...ref} />
            </div>
          </div>
        </header>

        <VenueMosaic venue={venue} priceFrom={from} />

        {closed && (
          <Notice tone="danger" title="Quán đã đóng cửa" className="mt-6">
            Thông tin dưới đây chỉ để tham khảo, quán không còn hoạt động.
          </Notice>
        )}

        <div className="flex items-start gap-16 md:mt-8">
          <div className="flex min-w-0 flex-1 flex-col">
            <Intro venue={venue} />
            <Features venue={venue} canBook={canBook} />

            {venue.events.length > 0 && (
              <section aria-labelledby="events-heading" className={SECTION}>
                <h2 id="events-heading" className={H2}>
                  Ưu đãi và thông báo
                </h2>
                <EventList events={venue.events} />
              </section>
            )}

            <div className={SECTION}>
              <PriceTable priceList={venue.priceList} />
            </div>
            <div className={SECTION}>
              <OpeningHoursCard hours={venue.openingHours} />
            </div>

            {venue.roomTypes.length > 0 && (
              <section aria-labelledby="rooms-heading" className={SECTION}>
                <h2 id="rooms-heading" className={H2}>
                  Các loại phòng
                </h2>
                <ul className="grid grid-cols-2 gap-4 lg:grid-cols-3">
                  {venue.roomTypes.map((rt) => (
                    <li key={rt.id} className="flex flex-col gap-2.5 rounded-card border border-border-soft p-5 max-md:p-4">
                      <BedDouble className="size-6 stroke-[1.6]" aria-hidden />
                      <b className="font-semibold">{rt.name}</b>
                      <span className="text-sm text-text-secondary">
                        {rt.minCapacity}–{rt.maxCapacity} người
                        {rt.rooms > 0 && ` · ${rt.rooms} phòng`}
                      </span>
                    </li>
                  ))}
                </ul>
                <p className="text-xs text-muted-foreground">Đặt tối thiểu {venue.minBookingMinutes} phút.</p>
              </section>
            )}

            <section id="location" aria-labelledby="location-heading" className={`${SECTION} scroll-mt-24`}>
              <h2 id="location-heading" className={H2}>
                Địa chỉ
              </h2>
              <span className="text-text-secondary">{fullAddress(venue)}</span>
              {venue.lat != null && venue.lng != null && (
                <div className="h-[200px] overflow-hidden rounded-[14px] md:h-[400px] md:rounded-card">
                  <LazyLocationMap name={venue.name} lat={venue.lat} lng={venue.lng} muted={closed} />
                </div>
              )}
              <div className="flex flex-wrap gap-x-6 gap-y-2 font-semibold">
                {venue.lat != null && venue.lng != null && (
                  <a
                    href={GOOGLE_DIRECTIONS(venue.lat, venue.lng)}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="underline underline-offset-2 hover:text-primary"
                  >
                    Chỉ đường
                  </a>
                )}
                {venue.phone && (
                  <a href={tel(venue.phone)} className="flex items-center gap-1.5 tabular-nums underline underline-offset-2 hover:text-primary">
                    <Phone className="size-4" aria-hidden />
                    {venue.phone}
                  </a>
                )}
                {venue.fanpageUrl && (
                  <a
                    href={venue.fanpageUrl}
                    target="_blank"
                    rel="noopener noreferrer nofollow"
                    className="underline underline-offset-2 hover:text-primary"
                  >
                    Fanpage
                  </a>
                )}
              </div>
            </section>

            <section aria-label="Dành cho chủ quán" className="flex flex-wrap gap-x-6 gap-y-2 py-8 text-sm">
              {!venue.hasOwner && (
                <span className="text-text-secondary">
                  Bạn là chủ quán này?{" "}
                  <Link href={`/owner/claim?venue=${venue.slug}`} className="font-semibold text-foreground underline underline-offset-2">
                    Nhận quán
                  </Link>
                </span>
              )}
              <Link
                href={`/owner/removal?venue=${venue.slug}`}
                className="font-medium text-zinc-600 underline underline-offset-2 hover:text-foreground"
              >
                Yêu cầu gỡ thông tin
              </Link>
            </section>
          </div>

          <aside className="sticky top-[104px] hidden w-[372px] shrink-0 lg:block">
            {canBook ? (
              <Button asChild size="lg" className="w-full">
                <Link href={`/venues/${venue.slug}/book`}>Đặt phòng</Link>
              </Button>
            ) : (
              <NoOnlineBooking venue={venue} />
            )}
          </aside>
        </div>
      </div>

      {canBook && <BookingBar slug={venue.slug} from={from} />}
    </>
  );
}

/** "Music box ở Cầu Giấy · 9 phòng · từ 2 đến 12 người". */
function Intro({ venue }: { venue: VenueDetail }) {
  const types = venue.roomTypes;
  const rooms = types.reduce((n, t) => n + t.rooms, 0);
  const min = types.length ? Math.min(...types.map((t) => t.minCapacity)) : null;
  const max = types.length ? Math.max(...types.map((t) => t.maxCapacity)) : null;
  const facts = [
    rooms > 0 ? `${rooms} phòng` : null,
    min != null ? `từ ${min} đến ${max} người` : null,
    types.length > 0 ? types.map((t) => t.name).join(", ") : null,
  ].filter(Boolean);
  return (
    <section className="flex flex-col gap-1 border-b border-divider pb-8 max-md:hidden">
      <h2 className={H2}>Music box{venue.ward ? ` ở ${venue.ward}` : ""}</h2>
      {facts.length > 0 && <span className="text-text-secondary">{facts.join(" · ")}</span>}
    </section>
  );
}

/** Up to three highlights: online booking, late nights, how trustworthy the prices are. */
function Features({ venue, canBook }: { venue: VenueDetail; canBook: boolean }) {
  const items: { icon: typeof Moon; title: string; text: string }[] = [];
  if (canBook) items.push({ icon: CalendarCheck, title: "Nhận đặt online", text: "Quán xác nhận trong khoảng 15 phút, chỗ được giữ trong lúc chờ." });
  else if (venue.status !== "CLOSED")
    items.push({ icon: PhoneCall, title: "Chưa nhận đặt online", text: "Gọi quán hoặc nhắn fanpage để giữ phòng." });
  const late = venue.openingHours.filter((h) => h.overnight && !(h.open.startsWith("00:00") && h.close.startsWith("00:00")));
  if (late.length > 0) {
    const days = [...new Set(late.map((h) => h.weekday))].sort();
    const close = late
      .map((h) => hhmm(h.close))
      .sort()
      .at(-1);
    items.push({
      icon: Moon,
      title: days.length === 7 ? "Mở qua đêm mỗi ngày" : "Mở qua đêm",
      text: `${formatDays(days)} mở đến ${close} sáng hôm sau.`,
    });
  }
  const list = venue.priceList;
  if (list) {
    const title =
      list.origin === "AI"
        ? "Bảng giá đọc từ nguồn công khai"
        : list.origin === "ADMIN"
          ? "Bảng giá do quản trị viên cập nhật"
          : "Bảng giá đã được quán xác nhận";
    items.push({ icon: BadgeCheck, title, text: `${PRICE_ORIGIN_LABEL[list.origin]} · áp dụng từ ${formatDate(list.effectiveFrom)}.` });
  }
  if (items.length === 0) return null;
  return (
    <section aria-label="Điểm nổi bật" className={SECTION}>
      <ul className="flex flex-col gap-6 max-md:gap-[18px]">
        {items.map((f) => (
          <li key={f.title} className="flex items-start gap-4">
            <f.icon className="mt-0.5 size-[26px] shrink-0 stroke-[1.6]" aria-hidden />
            <div className="flex flex-col gap-0.5">
              <b className="font-semibold max-md:text-sm">{f.title}</b>
              <span className="text-sm text-text-secondary">{f.text}</span>
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}

/** Right column when the venue does not take bookings here: how to reach it instead. */
function NoOnlineBooking({ venue }: { venue: VenueDetail }) {
  return (
    <div className="flex flex-col gap-3 rounded-card border border-border-soft p-6 shadow-card">
      <b className="text-lg font-semibold">Chưa nhận đặt online</b>
      <p className="text-sm text-text-secondary">
        {venue.status === "CLOSED"
          ? "Quán đã đóng cửa."
          : venue.hasOwner
            ? "Quán đang tạm ngừng nhận đặt online. Gọi hoặc nhắn quán để giữ phòng."
            : "Quán chưa dùng Music Box Hà Nội để nhận đơn. Gọi hoặc nhắn quán để giữ phòng."}
      </p>
      {venue.phone && venue.status !== "CLOSED" && (
        <a
          href={tel(venue.phone)}
          className="flex h-[52px] items-center justify-center gap-2 rounded-xl bg-primary font-semibold text-primary-foreground hover:bg-primary/90"
        >
          <Phone className="size-5" aria-hidden />
          Gọi {venue.phone}
        </a>
      )}
      {venue.fanpageUrl && (
        <a
          href={venue.fanpageUrl}
          target="_blank"
          rel="noopener noreferrer nofollow"
          className="text-center text-sm font-semibold underline underline-offset-2"
        >
          Nhắn qua fanpage
        </a>
      )}
    </div>
  );
}
