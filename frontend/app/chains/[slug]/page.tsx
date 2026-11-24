import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { Suspense } from "react";
import VenueCard from "@/components/venue/VenueCard";
import { getChain } from "@/lib/api/server";

export async function generateMetadata({ params }: PageProps<"/chains/[slug]">): Promise<Metadata> {
  const { slug } = await params;
  const chain = await getChain(slug);
  return { title: chain ? `Chuỗi ${chain.name} · Music Box Hà Nội` : "Music Box Hà Nội" };
}

export default function ChainPage({ params }: PageProps<"/chains/[slug]">) {
  return (
    <main className="mx-auto flex w-full max-w-3xl flex-1 flex-col gap-6 px-4 py-8 lg:px-6">
      <Link href="/" className="text-sm text-zinc-500 hover:underline">
        ← Tìm quán khác
      </Link>
      <Suspense fallback={<p className="text-sm text-zinc-500">Đang tải…</p>}>
        <ChainContent params={params} />
      </Suspense>
    </main>
  );
}

async function ChainContent({ params }: { params: PageProps<"/chains/[slug]">["params"] }) {
  const { slug } = await params;
  const chain = await getChain(slug);
  if (!chain) notFound();
  return (
    <>
      <header>
        <h1 className="text-3xl font-bold tracking-tight">Chuỗi {chain.name}</h1>
        <p className="mt-1 text-zinc-600 dark:text-zinc-400">{chain.venues.length} cơ sở đang hoạt động</p>
      </header>
      <ul className="flex flex-col gap-3">
        {chain.venues.map((v) => (
          <VenueCard key={v.id} venue={v} />
        ))}
      </ul>
    </>
  );
}
