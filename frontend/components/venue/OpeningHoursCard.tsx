"use client";

import { useState } from "react";
import { useHanoiNow } from "@/hooks/use-hanoi-now";
import type { OpeningHour } from "@/lib/types/venue";
import { cn } from "@/lib/utils";
import { hoursOfDay, weekdayLong } from "@/lib/venue/format";

/** Monday–Thursday in the first column, Friday–Sunday in the second (as read down each column). */
const ORDER = [1, 5, 2, 6, 3, 7, 4];

/** The week's opening hours, today in bold. On mobile only today shows until "Cả tuần" is pressed. */
export default function OpeningHoursCard({ hours }: { hours: OpeningHour[] }) {
  const now = useHanoiNow();
  const [all, setAll] = useState(false);
  return (
    <section aria-labelledby="hours-heading" className="flex flex-col gap-5 max-md:gap-3">
      <div className="flex items-center justify-between gap-3">
        <div className="flex flex-col">
          <h2 id="hours-heading" className="text-[22px] leading-7 font-semibold max-md:text-lg max-md:leading-6">
            Giờ mở cửa
          </h2>
          {now && hours.length > 0 && (
            <span className="text-sm text-text-secondary tabular-nums md:hidden">Hôm nay {hoursOfDay(hours, now.weekday)}</span>
          )}
        </div>
        {hours.length > 0 && (
          <button
            type="button"
            onClick={() => setAll((a) => !a)}
            aria-expanded={all}
            className="cursor-pointer text-sm font-semibold underline underline-offset-2 md:hidden"
          >
            {all ? "Thu gọn" : "Cả tuần"}
          </button>
        )}
      </div>
      {hours.length > 0 ? (
        <div className={cn("flex-col gap-3", all ? "flex" : "hidden md:flex")}>
          <dl className="grid grid-cols-1 gap-x-12 md:grid-cols-2">
            {ORDER.map((d) => {
              const today = now?.weekday === d;
              return (
                <div key={d} className={cn("flex justify-between py-2 tabular-nums", today && "font-semibold")}>
                  <dt>
                    {weekdayLong(d)}
                    {today && " · hôm nay"}
                  </dt>
                  <dd>{hoursOfDay(hours, d)}</dd>
                </div>
              );
            })}
          </dl>
          <p className="text-xs text-muted-foreground">Giờ đóng sau 00:00 là của ngày hôm sau.</p>
        </div>
      ) : (
        <p className="text-text-secondary">Chưa có thông tin giờ mở cửa.</p>
      )}
    </section>
  );
}
