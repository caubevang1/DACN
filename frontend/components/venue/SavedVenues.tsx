"use client";

import { Heart } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Notice } from "@/components/common/Notice";
import { Button } from "@/components/ui/button";
import VenueTile, { VenueTileSkeleton } from "@/components/venue/VenueTile";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { useSavedIds } from "@/lib/saved/SavedVenues";
import type { VenuePage } from "@/lib/types/venue";

/** Venues the user saved with the heart, newest first. Unsaving one takes it off the list at once. */
export default function SavedVenues() {
  const { status, authRequest } = useAuth();
  const router = useRouter();
  const ids = useSavedIds();
  const [page, setPage] = useState<VenuePage | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (status === "anonymous") router.replace("/login?next=/saved");
  }, [status, router]);

  useEffect(() => {
    if (status !== "authenticated") return;
    let live = true;
    authRequest<VenuePage>("/me/saved?size=200")
      .then((p) => live && setPage(p))
      .catch((e) => live && setError(e instanceof ApiError ? e.message : "Không tải được danh sách quán đã lưu"));
    return () => {
      live = false;
    };
  }, [status, authRequest]);

  if (error) return <Notice tone="danger">{error}</Notice>;
  if (!page) {
    return (
      <div className="grid grid-cols-1 gap-x-6 gap-y-8 sm:grid-cols-[repeat(auto-fill,minmax(260px,1fr))]" role="status" aria-label="Đang tải">
        {Array.from({ length: 4 }, (_, i) => (
          <VenueTileSkeleton key={i} />
        ))}
      </div>
    );
  }

  const items = ids ? page.items.filter((v) => ids.has(v.id)) : page.items;
  if (items.length === 0) {
    return (
      <NoSavedVenues>
        <Button asChild variant="tool" size="lg">
          <Link href="/">Tìm quán</Link>
        </Button>
      </NoSavedVenues>
    );
  }
  return (
    <ul className="grid grid-cols-1 gap-x-6 gap-y-8 sm:grid-cols-[repeat(auto-fill,minmax(260px,1fr))]">
      {items.map((v) => (
        <li key={v.id}>
          <VenueTile venue={v} />
        </li>
      ))}
    </ul>
  );
}

/** Nothing saved yet; `children` is the button that leads to the venues. */
export function NoSavedVenues({ children }: { children: React.ReactNode }) {
  return (
    <section className="flex flex-col items-start gap-6 rounded-card border border-dashed border-border-soft bg-background p-7 md:flex-row md:items-center">
      <div className="flex flex-1 flex-col gap-1.5">
        <Heart className="mb-1 size-6" aria-hidden />
        <h2 className="text-lg font-semibold">Chưa lưu quán nào</h2>
        <p className="text-text-secondary">Bấm hình trái tim trên thẻ quán để lưu lại và đặt nhanh lần sau.</p>
      </div>
      {children}
    </section>
  );
}
