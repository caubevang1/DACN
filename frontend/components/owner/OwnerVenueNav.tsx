"use client";

import { ChevronDown, ChevronLeft, ExternalLink } from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { StatusBadge } from "@/components/common/StatusBadge";
import { VenueThumb } from "@/components/common/VenueThumb";
import { Button } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuRadioGroup, DropdownMenuRadioItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { Skeleton } from "@/components/ui/skeleton";
import { ownerVenueStatus } from "@/lib/ui/status";
import { useCurrentOwnerVenue, venueIdInPath } from "./useCurrentOwnerVenue";

/**
 * Bar above every venue page of the owner portal: back to today, the venue being worked on (switching keeps the
 * section) and its public page. Each page sets its own heading.
 */
export default function OwnerVenueNav() {
  const pathname = usePathname();
  const router = useRouter();
  const { venues, current } = useCurrentOwnerVenue(pathname);
  if (!venueIdInPath(pathname)) return null;

  const switchTo = (id: string) => router.push(pathname.replace(/^\/owner\/venues\/\d+/, `/owner/venues/${id}`));

  return (
    <div className="mx-auto flex w-full max-w-[1440px] flex-wrap items-center justify-between gap-3 px-5 pt-5 md:px-12">
      <Link href="/owner" className="flex items-center gap-1 text-sm text-text-secondary hover:text-foreground">
        <ChevronLeft className="size-4" aria-hidden />
        Hôm nay
      </Link>
      <div className="flex min-w-0 items-center gap-3">
        {venues === null ? (
          <Skeleton className="h-10 w-56 rounded-full" />
        ) : (
          current && (
            <>
              <DropdownMenu>
                <DropdownMenuTrigger asChild disabled={venues.length < 2}>
                  <Button variant="outline" className="h-10 max-w-[min(360px,70vw)] rounded-full pr-3 pl-1.5 disabled:opacity-100">
                    <VenueThumb name={current.name} src={current.avatarUrl} className="size-7 rounded-full text-[10px]" />
                    <span className="truncate">{current.name}</span>
                    <StatusBadge status={ownerVenueStatus(current.status)} className="max-sm:hidden" />
                    {venues.length > 1 && <ChevronDown aria-hidden />}
                  </Button>
                </DropdownMenuTrigger>
                <DropdownMenuContent align="end" className="min-w-64">
                  <DropdownMenuRadioGroup value={String(current.id)} onValueChange={switchTo}>
                    {venues.map((v) => (
                      <DropdownMenuRadioItem key={v.id} value={String(v.id)}>
                        {v.name}
                      </DropdownMenuRadioItem>
                    ))}
                  </DropdownMenuRadioGroup>
                </DropdownMenuContent>
              </DropdownMenu>
              <Link
                href={`/venues/${current.slug}`}
                className="flex shrink-0 items-center gap-1 text-sm font-semibold underline underline-offset-2 max-sm:hidden"
              >
                Xem trang quán
                <ExternalLink className="size-3.5" aria-hidden />
              </Link>
            </>
          )
        )}
      </div>
    </div>
  );
}
