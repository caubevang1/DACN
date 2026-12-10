import { StatusBadge } from "@/components/common/StatusBadge";
import type { VenueEvent } from "@/lib/types/venue";
import { eventType } from "@/lib/ui/status";
import { cn } from "@/lib/utils";
import { formatDate, fromFanpage } from "@/lib/venue/format";

function period(e: VenueEvent) {
  const range = e.startDate === e.endDate ? formatDate(e.startDate) : `${formatDate(e.startDate)} – ${formatDate(e.endDate)}`;
  return e.endGuessed ? `${range} (ngày kết thúc ước tính)` : range;
}

type Props = {
  events: VenueEvent[];
  /** cards side by side (venue page) or one under another (narrow panels) */
  layout?: "row" | "stack";
};

/** Current promotions and notices as cards. Ones read from the fanpage look provisional (dashed, grey). */
export default function EventList({ events, layout = "row" }: Props) {
  if (events.length === 0) return null;
  return (
    <ul className={cn("grid gap-4", layout === "row" ? "grid-cols-1 sm:grid-cols-2 lg:grid-cols-3" : "grid-cols-1")}>
      {events.map((e) => {
        const unconfirmed = fromFanpage(e.sourceChannel);
        return (
          <li
            key={e.id}
            className={cn("flex min-w-0 flex-col gap-2 rounded-card border border-border-soft p-5", unconfirmed && "border-dashed bg-background")}
          >
            <StatusBadge status={eventType(e.type)} className="self-start" />
            <h3 className="text-base font-semibold">{e.title}</h3>
            {e.conditions && <p className="text-sm text-text-secondary">{e.conditions}</p>}
            {unconfirmed && <p className="text-xs text-muted-foreground">Từ fanpage · chưa được quán xác nhận</p>}
            <div className="mt-auto flex flex-wrap items-center justify-between gap-x-3 gap-y-1 pt-1 text-sm">
              <span className="tabular-nums">{period(e)}</span>
              {e.sourceUrl && (
                <a
                  href={e.sourceUrl}
                  target="_blank"
                  rel="noopener noreferrer nofollow"
                  className="font-semibold underline underline-offset-2 hover:text-primary"
                >
                  {unconfirmed ? "Xem bài gốc" : "Nguồn"}
                </a>
              )}
            </div>
          </li>
        );
      })}
    </ul>
  );
}
