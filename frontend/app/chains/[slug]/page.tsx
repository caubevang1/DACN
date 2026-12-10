import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { Suspense } from "react";
import { Loading } from "@/components/common/Loading";
import { VenueThumb } from "@/components/common/VenueThumb";
import ChainVenues from "@/components/venue/ChainVenues";
import { getChain } from "@/lib/api/server";

export async function generateMetadata({ params }: PageProps<"/chains/[slug]">): Promise<Metadata> {
  const { slug } = await params;
  const chain = await getChain(slug);
  return { title: chain ? `Chuỗi ${chain.name} · Music Box Hà Nội` : "Music Box Hà Nội" };
}

export default function ChainPage({ params }: PageProps<"/chains/[slug]">) {
  return (
    <main className="mx-auto flex w-full max-w-[1280px] flex-1 flex-col gap-10 px-5 pt-6 pb-16 md:px-12 md:pt-10 md:pb-[72px]">
      <Suspense fallback={<Loading />}>
        <ChainContent params={params} />
      </Suspense>
    </main>
  );
}

async function ChainContent({ params }: { params: PageProps<"/chains/[slug]">["params"] }) {
  const { slug } = await params;
  const chain = await getChain(slug);
  if (!chain) notFound();
  const prices = chain.venues.flatMap((v) => (v.priceFrom != null ? [v.priceFrom] : []));
  const wards = new Set(chain.venues.flatMap((v) => (v.ward ? [v.ward] : [])));
  const stats = [
    { label: "Giá từ", value: prices.length ? `${Math.round(Math.min(...prices) / 1000)}k` : "—", unit: prices.length ? "/giờ" : "" },
    { label: "Mở muộn nhất", value: chain.latestClose ?? "—", unit: "" },
    { label: "Có mặt ở", value: String(wards.size), unit: "phường" },
  ];
  return (
    <>
      <header className="flex flex-wrap items-center gap-8 max-md:gap-5">
        <VenueThumb name={chain.name} className="size-[160px] rounded-[28px] text-[56px] max-md:size-24 max-md:rounded-[20px] max-md:text-[34px]" />
        <div className="flex min-w-[min(320px,100%)] flex-1 flex-col gap-2">
          <span className="text-sm text-text-secondary">Chuỗi music box</span>
          <h1 className="text-[28px] leading-[34px] font-semibold tracking-[-.01em] md:text-4xl md:leading-[42px]">Chuỗi {chain.name}</h1>
          <p className="text-text-secondary">
            <b className="font-semibold text-foreground tabular-nums">{chain.venues.length}</b> cơ sở đang hoạt động
            {chain.closedVenues > 0 && <> · {chain.closedVenues} cơ sở đã ngừng</>}
            {chain.fanpageUrl && (
              <>
                {" · "}
                <a
                  href={chain.fanpageUrl}
                  target="_blank"
                  rel="noopener noreferrer nofollow"
                  className="font-semibold text-foreground underline underline-offset-2"
                >
                  Fanpage
                </a>
              </>
            )}
          </p>
        </div>
        <dl className="grid w-full grid-cols-3 gap-3 md:w-auto">
          {stats.map((s) => (
            <div key={s.label} className="flex flex-col gap-1 rounded-card border border-divider p-5 max-md:p-4 md:min-w-[150px]">
              <dt className="text-sm text-text-secondary">{s.label}</dt>
              <dd className="text-[26px] leading-[30px] font-semibold tabular-nums max-md:text-xl">
                {s.value}
                {s.unit && <span className="text-sm font-normal text-text-secondary"> {s.unit}</span>}
              </dd>
            </div>
          ))}
        </dl>
      </header>
      <ChainVenues chain={chain.name} venues={chain.venues} />
    </>
  );
}
