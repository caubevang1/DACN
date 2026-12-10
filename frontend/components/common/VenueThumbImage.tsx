"use client";

import { useEffect, useRef, useState } from "react";

import { cn } from "@/lib/utils";

/** Venue picture over the monogram tile; hides itself when the image fails, so the monogram shows again. */
export function VenueThumbImage({ src, muted }: { src: string; muted: boolean }) {
  const img = useRef<HTMLImageElement>(null);
  const [failed, setFailed] = useState(false);

  // a server-rendered image can fail before hydration, when onError is not attached yet
  useEffect(() => {
    const el = img.current;
    if (el && el.complete && el.naturalWidth === 0) setFailed(true);
  }, [src]);

  if (failed) return null;
  return (
    // eslint-disable-next-line @next/next/no-img-element -- small cached API image, no optimizer needed
    <img
      ref={img}
      src={src}
      alt=""
      loading="lazy"
      onError={() => setFailed(true)}
      className={cn("absolute inset-0 size-full object-cover", muted && "opacity-70 grayscale")}
    />
  );
}
