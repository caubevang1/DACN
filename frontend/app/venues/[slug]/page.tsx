import type { Metadata } from "next";
import Link from "next/link";
import { notFound, permanentRedirect } from "next/navigation";
import { Suspense } from "react";
import OpenStatus from "@/components/venue/OpenStatus";
import PriceTable from "@/components/venue/PriceTable";
import VenueLocationMap from "@/components/venue/VenueLocationMap";
import { getVenue } from "@/lib/api/server";
import type { VenueDetail, VenueEvent } from "@/lib/types/venue";
import { formatDate, fromFanpage, hoursOfDay, weekdayLong } from "@/lib/venue/format";

const EVENT_LABEL: Record<VenueEvent["type"], string> = {
  PROMOTION: "Ưu đãi",
  TEMP_CLOSED: "Tạm đóng cửa",
  HOURS_CHANGE: "Đổi giờ mở cửa",
  OPENING: "Khai trương",
  OTHER: "Thông báo",
};

export async function generateMetadata({ params }: PageProps<"/venues/[slug]">): Promise<Metadata> {
  const { slug } = await params;
  const venue = await getVenue(slug);
  if (!venue || venue.status === "MERGED") return { title: "Music Box Hà Nội" };
  return {
    title: `${venue.name} · Music Box Hà Nội`,
    description: [venue.address, venue.priceList ? "Bảng giá có nguồn và ngày xác nhận" : null]
      .filter(Boolean)
      .join(" · "),
  };
}

export default function VenuePage({ params }: PageProps<"/venues/[slug]">) {
  return (
    <main className="mx-auto flex w-full max-w-5xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <Link href="/" className="text-sm text-zinc-500 hover:underline">
        ← Tìm quán khác
      </Link>
      <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải thông tin quán…</p>}>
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

function VenueView({ venue }: { venue: VenueDetail }) {
  const closed = venue.status === "CLOSED";
  return (
    <article className="flex flex-col gap-8">
      <header className="flex flex-col gap-2">
        <div className="flex flex-wrap items-center gap-3">
          <h1 className="text-3xl font-bold tracking-tight">{venue.name}</h1>
          <OpenStatus hours={venue.openingHours} closed={closed} />
        </div>
        {venue.address && <p className="text-zinc-600 dark:text-zinc-400">{venue.address}</p>}
        <div className="flex flex-wrap gap-x-4 gap-y-1 text-sm">
          {venue.chain && (
            <Link href={`/chains/${venue.chain.slug}`} className="underline">
              Chuỗi {venue.chain.name}
            </Link>
          )}
          {venue.phone && (
            <a href={`tel:${venue.phone.replace(/\s/g, "")}`} className="underline">
              {venue.phone}
            </a>
          )}
          {venue.fanpageUrl && (
            <a href={venue.fanpageUrl} target="_blank" rel="noopener noreferrer nofollow" className="underline">
              Fanpage
            </a>
          )}
        </div>
        {!closed && venue.hasOwner && venue.priceList && (
          <Link
            href={`/venues/${venue.slug}/book`}
            className="mt-2 self-start rounded-lg bg-emerald-600 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-700"
          >
            Đặt phòng
          </Link>
        )}
      </header>

      {venue.events.length > 0 && (
        <section className="flex flex-col gap-2" aria-labelledby="events-heading">
          <h2 id="events-heading" className="text-lg font-semibold">
            Ưu đãi và thông báo
          </h2>
          <ul className="flex flex-col gap-2">
            {venue.events.map((e) => (
              <li key={e.id} className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm dark:border-amber-900 dark:bg-amber-950/40">
                <p className="font-medium">
                  <span className="mr-2 rounded bg-amber-200 px-1.5 py-0.5 text-xs dark:bg-amber-900">{EVENT_LABEL[e.type]}</span>
                  {e.title}
                </p>
                {e.conditions && <p className="mt-1 text-zinc-600 dark:text-zinc-400">{e.conditions}</p>}
                <p className="mt-1 text-zinc-500">
                  {formatDate(e.startDate)} – {formatDate(e.endDate)}
                  {e.endGuessed && " (ngày kết thúc ước tính)"}
                  {fromFanpage(e.sourceChannel) && " · Từ fanpage · chưa được quán xác nhận"}
                  {e.sourceUrl && (
                    <>
                      {" · "}
                      <a href={e.sourceUrl} target="_blank" rel="noopener noreferrer nofollow" className="underline">
                        {fromFanpage(e.sourceChannel) ? "xem bài gốc" : "nguồn"}
                      </a>
                    </>
                  )}
                </p>
              </li>
            ))}
          </ul>
        </section>
      )}

      <div className="grid gap-8 lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <section className="flex flex-col gap-3" aria-labelledby="price-heading">
          <h2 id="price-heading" className="text-lg font-semibold">
            Bảng giá
          </h2>
          {venue.priceList ? (
            <PriceTable priceList={venue.priceList} />
          ) : (
            <p className="rounded-xl border border-dashed border-zinc-300 p-6 text-sm text-zinc-500 dark:border-zinc-700">
              Chưa có bảng giá đã xác minh cho quán này.
            </p>
          )}
        </section>

        <aside className="flex flex-col gap-6">
          <section aria-labelledby="hours-heading">
            <h2 id="hours-heading" className="mb-2 text-lg font-semibold">
              Giờ mở cửa
            </h2>
            {venue.openingHours.length > 0 ? (
              <table className="w-full text-sm">
                <tbody>
                  {[1, 2, 3, 4, 5, 6, 7].map((d) => (
                    <tr key={d} className="border-b border-zinc-100 last:border-0 dark:border-zinc-800">
                      <th scope="row" className="py-1.5 text-left font-normal text-zinc-600 dark:text-zinc-400">
                        {weekdayLong(d)}
                      </th>
                      <td className="py-1.5 text-right">{hoursOfDay(venue.openingHours, d)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            ) : (
              <p className="text-sm text-zinc-500">Chưa có thông tin giờ mở cửa.</p>
            )}
          </section>

          {venue.roomTypes.length > 0 && (
            <section aria-labelledby="rooms-heading">
              <h2 id="rooms-heading" className="mb-2 text-lg font-semibold">
                Loại phòng
              </h2>
              <ul className="text-sm">
                {venue.roomTypes.map((rt) => (
                  <li key={rt.id} className="flex justify-between border-b border-zinc-100 py-1.5 last:border-0 dark:border-zinc-800">
                    <span>{rt.name}</span>
                    <span className="text-zinc-500">
                      {rt.minCapacity}–{rt.maxCapacity} người
                    </span>
                  </li>
                ))}
              </ul>
              <p className="mt-2 text-xs text-zinc-500">Đặt tối thiểu {venue.minBookingMinutes} phút.</p>
            </section>
          )}

          {venue.lat != null && venue.lng != null && (
            <section aria-label="Vị trí quán" className="h-64 overflow-hidden rounded-xl border border-zinc-200 dark:border-zinc-800">
              <VenueLocationMap id={venue.id} slug={venue.slug} name={venue.name} lat={venue.lat} lng={venue.lng} />
            </section>
          )}

          <section aria-label="Dành cho chủ quán" className="flex flex-col gap-1 text-xs text-zinc-500">
            {!venue.hasOwner && (
              <Link href={`/owner/claim?venue=${venue.slug}`} className="underline">
                Bạn là chủ quán này? Nhận quán để tự cập nhật thông tin
              </Link>
            )}
            <Link href={`/owner/removal?venue=${venue.slug}`} className="underline">
              Yêu cầu gỡ thông tin
            </Link>
          </section>
        </aside>
      </div>
    </article>
  );
}
