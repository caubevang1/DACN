import { Music } from "lucide-react";
import Link from "next/link";

export default function Logo() {
  return (
    <Link href="/" className="flex shrink-0 items-center gap-2.5 text-[15px] font-bold tracking-tight whitespace-nowrap md:text-base">
      <span className="flex size-7 items-center justify-center rounded-lg bg-primary text-primary-foreground md:size-[30px]">
        <Music className="size-4" aria-hidden />
      </span>
      Music Box Hà Nội
    </Link>
  );
}
