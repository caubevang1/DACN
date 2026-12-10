"use client";

import { StatusBadge } from "@/components/common/StatusBadge";
import { useHanoiNow } from "@/hooks/use-hanoi-now";
import type { OpeningHour } from "@/lib/types/venue";
import { venueOpenStatus } from "@/lib/ui/status";
import { closingTime } from "@/lib/venue/format";

type Props = { hours: OpeningHour[]; closed?: boolean; long?: boolean; className?: string };

/** "Đang mở cửa · đến 02:00" from the opening hours, in Hanoi time. */
export default function OpenStatus({ hours, closed, long, className }: Props) {
  const now = useHanoiNow();
  if (closed) return <StatusBadge status={venueOpenStatus("GONE")} className={className} />;
  if (hours.length === 0) return <StatusBadge status={venueOpenStatus("UNKNOWN")} className={className} />;
  if (!now) return null;
  const until = closingTime(hours, now.weekday, now.minutes);
  const look = venueOpenStatus(until != null ? "OPEN" : "CLOSED", long);
  return <StatusBadge status={long && until ? { ...look, label: `${look.label} · đến ${until}` } : look} className={className} />;
}
