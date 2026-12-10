"use client";

import { RotateCw, TriangleAlert } from "lucide-react";
import { useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import { Toggle } from "@/components/ui/toggle";
import { BOUNDS_KEYS, filterChips, without, type FilterChipInfo } from "@/lib/search/params";
import { useVenuesRequest } from "@/lib/search/useVenuesRequest";
import { addDays, hanoiToday } from "@/lib/types/booking";

type Props = { params: URLSearchParams; onApply: (next: URLSearchParams) => void };

type Relax = FilterChipInfo & { gain: number };

/** Empty result: offers to drop one filter at a time, with how many venues each would bring back. */
export default function NoResults({ params, onApply }: Props) {
  const query = params.toString();
  const request = useVenuesRequest();
  const [relax, setRelax] = useState<{ query: string; items: Relax[] } | null>(null);

  useEffect(() => {
    const p = new URLSearchParams(query);
    const chips = filterChips(p);
    if (p.get("q")) chips.push({ label: `từ khóa “${p.get("q")}”`, keys: ["q"] });
    const controller = new AbortController();
    Promise.all(
      chips.slice(0, 4).map((c) => {
        const q = without(p, c.keys);
        q.set("size", "1");
        return request(q, controller.signal)
          .then((page) => ({ ...c, gain: page.total }))
          .catch(() => ({ ...c, gain: 0 }));
      }),
    ).then((items) => {
      if (!controller.signal.aborted) setRelax({ query, items: items.filter((i) => i.gain > 0) });
    });
    return () => controller.abort();
  }, [query, request]);

  const items = relax?.query === query ? relax.items : [];
  const anyFilter = filterChips(params).length > 0 || params.has("q");
  // a time window today can move to tomorrow
  const timed = params.has("from") && params.has("to") && (params.get("date") ?? hanoiToday()) === hanoiToday();

  function tomorrow() {
    const next = without(params, ["date"]);
    next.set("date", addDays(hanoiToday(), 1));
    onApply(next);
  }

  return (
    <section className="flex flex-col gap-4 py-10">
      <span className="text-xs font-medium text-muted-foreground">Không có kết quả</span>
      <h2 className="text-[28px] leading-[34px] font-semibold tracking-[-.01em]">Không có quán nào khớp bộ lọc</h2>
      <p className="max-w-[460px] text-text-secondary">
        {anyFilter
          ? items.length > 0 || timed
            ? "Bỏ bớt một điều kiện để xem thêm:"
            : "Thử nới khoảng giá, bỏ khung giờ hoặc tăng bán kính."
          : "Khu vực này chưa có quán nào. Thử kéo bản đồ sang chỗ khác."}
      </p>
      {(items.length > 0 || timed) && (
        <div className="flex flex-wrap gap-2">
          {items.map((i) => (
            <Toggle
              key={i.label}
              variant="pill"
              size="pill"
              pressed={false}
              onPressedChange={() => onApply(without(params, i.keys))}
              className="text-sm font-normal"
            >
              Bỏ “{i.label}” <b className="font-semibold text-primary tabular-nums">+{i.gain} quán</b>
            </Toggle>
          ))}
          {timed && (
            <Toggle variant="pill" size="pill" pressed={false} onPressedChange={tomorrow} className="text-sm font-normal">
              Đổi sang ngày mai
            </Toggle>
          )}
        </div>
      )}
      {anyFilter && (
        <Button variant="link" className="mt-2 self-start px-0" onClick={() => onApply(keepArea(params))}>
          Xóa tất cả bộ lọc
        </Button>
      )}
    </section>
  );
}

/** The list could not load: the filters stay, one button to try again. */
export function LoadError({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <section className="flex flex-col gap-4 py-10" role="alert">
      <span className="text-xs font-medium text-muted-foreground">Lỗi tải dữ liệu</span>
      <span className="flex size-14 items-center justify-center rounded-card bg-destructive-soft text-destructive">
        <TriangleAlert className="size-6" aria-hidden />
      </span>
      <h2 className="text-[28px] leading-[34px] font-semibold tracking-[-.01em]">Không tải được danh sách quán</h2>
      <p className="max-w-[460px] text-text-secondary">{message}</p>
      <Button variant="tool" size="lg" className="self-start" onClick={onRetry}>
        <RotateCw aria-hidden />
        Thử lại
      </Button>
    </section>
  );
}

/** Only the map area survives "clear all". */
function keepArea(p: URLSearchParams): URLSearchParams {
  const next = new URLSearchParams();
  for (const key of BOUNDS_KEYS) {
    const v = p.get(key);
    if (v) next.set(key, v);
  }
  return next;
}
