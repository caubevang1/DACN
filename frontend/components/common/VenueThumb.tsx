import { VenueThumbImage } from "@/components/common/VenueThumbImage";
import { cn } from "@/lib/utils";

const GENERIC = new Set(["music", "box", "musicbox", "karaoke", "quan", "phong"]);

/** Two-letter monogram from the meaningful words of a venue name ("Sing Box Tây Sơn" -> "ST"). */
export function monogram(name: string): string {
  const words = name
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/đ/gi, "d")
    .split(/[^A-Za-z0-9]+/)
    .filter((w) => w && !GENERIC.has(w.toLowerCase()));
  if (words.length === 0) return "MB";
  if (words.length === 1) return words[0].slice(0, 2).toUpperCase();
  return (words[0][0] + words[1][0]).toUpperCase();
}

type Props = { name: string; src?: string | null; muted?: boolean; className?: string };

/** Venue picture (uploaded or fanpage avatar); the monogram on a soft striped tile when there is none. */
export function VenueThumb({ name, src, muted = false, className }: Props) {
  return (
    <div
      aria-hidden
      className={cn(
        "relative flex shrink-0 items-center justify-center overflow-hidden rounded-[10px] font-bold tracking-tight",
        muted ? "bg-muted text-muted-foreground" : "bg-accent text-primary",
        className,
      )}
    >
      <span
        className={cn(
          "absolute inset-0",
          muted
            ? "bg-[repeating-linear-gradient(90deg,transparent_0_10px,rgb(24_24_27/0.04)_10px_12px)]"
            : "bg-[repeating-linear-gradient(90deg,transparent_0_10px,rgb(124_58_237/0.07)_10px_12px)]",
        )}
      />
      <span className="relative">{monogram(name)}</span>
      {src && <VenueThumbImage src={src} muted={muted} />}
    </div>
  );
}
