"use client";

import { ChevronLeft, Heart, Share2 } from "lucide-react";
import { useRouter } from "next/navigation";
import { Button } from "@/components/ui/button";
import { useSavedVenue } from "@/lib/saved/SavedVenues";
import { sharePage } from "@/lib/share";
import { cn } from "@/lib/utils";

type Props = { id: number; slug: string; name: string };

/** "Chia sẻ" and "Lưu" next to the venue name (desktop). */
export function VenueActions({ id, slug, name }: Props) {
  const { saved, toggle } = useSavedVenue(id, name);
  return (
    <div className="flex gap-1">
      <Button variant="ghost" size="sm" onClick={() => void sharePage(name, `/venues/${slug}`)}>
        <Share2 aria-hidden />
        <span className="underline underline-offset-2">Chia sẻ</span>
      </Button>
      <Button variant="ghost" size="sm" onClick={toggle} aria-pressed={saved}>
        <Heart className={cn(saved && "fill-primary text-primary")} aria-hidden />
        <span className="underline underline-offset-2">{saved ? "Đã lưu" : "Lưu"}</span>
      </Button>
    </div>
  );
}

const ROUND = "flex size-9 cursor-pointer items-center justify-center rounded-full bg-card shadow-md hover:bg-muted";

/** Mobile: back, share and save as round buttons over the cover picture. */
export function CoverButtons({ id, slug, name }: Props) {
  const router = useRouter();
  const { saved, toggle } = useSavedVenue(id, name);
  return (
    <>
      <button
        type="button"
        aria-label="Quay lại"
        className={cn(ROUND, "absolute top-3.5 left-4")}
        onClick={() => (window.history.length > 1 ? router.back() : router.push("/"))}
      >
        <ChevronLeft className="size-5" aria-hidden />
      </button>
      <span className="absolute top-3.5 right-4 flex gap-2">
        <button type="button" aria-label="Chia sẻ" className={ROUND} onClick={() => void sharePage(name, `/venues/${slug}`)}>
          <Share2 className="size-[18px]" aria-hidden />
        </button>
        <button type="button" aria-label={saved ? `Bỏ lưu ${name}` : `Lưu ${name}`} aria-pressed={saved} className={ROUND} onClick={toggle}>
          <Heart className={cn("size-[18px]", saved && "fill-primary text-primary")} aria-hidden />
        </button>
      </span>
    </>
  );
}
