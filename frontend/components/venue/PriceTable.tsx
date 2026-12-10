import { BadgeCheck, ExternalLink, ReceiptText } from "lucide-react";
import { Notice } from "@/components/common/Notice";
import type { PriceGroup, PriceList, PriceRule } from "@/lib/types/venue";
import { priceOrigin } from "@/lib/ui/status";
import { formatMoney } from "@/lib/types/booking";
import { formatDate, formatDays, formatTimeRange, fromFanpage } from "@/lib/venue/format";
import PriceTabs from "./PriceTabs";

const SOURCE_LABEL: Record<string, string> = {
  POST: "Bài đăng fanpage",
  IMAGE: "Ảnh bảng giá",
  GOOGLE_MAPS: "Google Maps",
  OWNER: "Chủ quán gửi",
  ADMIN: "Quản trị viên",
};

export const capacity = (g: PriceGroup) => `${g.minCapacity === g.maxCapacity ? g.maxCapacity : `${g.minCapacity}–${g.maxCapacity}`} người`;

export function ruleWhen(r: PriceRule): string {
  return `${formatDays(r.days)} · ${formatTimeRange(r.start, r.end)}${r.end <= r.start ? " (qua đêm)" : ""}`;
}

export function RulePrice({ rule }: { rule: PriceRule }) {
  return (
    <>
      <b className="font-semibold">{formatMoney(rule.pricePerHour)}</b>
      <span className="text-muted-foreground">/giờ</span>
      {rule.unitGuessed && (
        <span className="ml-1 text-xs font-normal text-warning-foreground" title="Nguồn chỉ ghi số, đơn vị được suy đoán">
          (đơn vị suy đoán)
        </span>
      )}
    </>
  );
}

/** Price section of the venue page: who confirmed it and since when, then the prices of one room type at a time. */
export default function PriceTable({ priceList }: { priceList: PriceList | null }) {
  if (!priceList) {
    return (
      <section aria-labelledby="price-heading" className="flex flex-col gap-4">
        <h2 id="price-heading" className="text-[22px] leading-7 font-semibold">
          Bảng giá
        </h2>
        <div className="flex items-center gap-3 rounded-card border border-dashed border-border-soft p-4">
          <ReceiptText className="size-6 shrink-0 stroke-[1.6] text-muted-foreground" aria-hidden />
          <div>
            <p className="font-semibold">Chưa có bảng giá đã xác minh</p>
            <p className="text-sm text-text-secondary">Gọi quán hoặc xem fanpage để biết giá.</p>
          </div>
        </div>
      </section>
    );
  }

  const { source } = priceList;
  const fanpage = priceList.origin === "AI" && fromFanpage(source?.channel);
  const origin = fanpage ? "Từ fanpage · chưa được quán xác nhận" : priceOrigin(priceList.origin).label;

  return (
    <section aria-labelledby="price-heading" className="flex flex-col gap-5">
      <div className="flex flex-wrap items-baseline justify-between gap-3">
        <h2 id="price-heading" className="text-[22px] leading-7 font-semibold">
          Bảng giá
        </h2>
        <span className="text-sm text-text-secondary tabular-nums">
          {origin} · áp dụng từ {formatDate(priceList.effectiveFrom)}
        </span>
      </div>

      <PriceTabs
        groups={priceList.groups.map((g) => ({
          id: g.roomTypeId,
          name: g.roomType,
          capacity: capacity(g),
          rows: g.rules.map((r, j) => ({ key: j, when: ruleWhen(r), price: <RulePrice rule={r} /> })),
        }))}
      />

      {priceList.stale && (
        <Notice tone="warning">
          Bảng giá áp dụng từ {formatDate(priceList.effectiveFrom)}, đã lâu chưa được cập nhật. Giá thực tế có thể khác, hãy gọi quán để chắc chắn.
        </Notice>
      )}

      <p className="flex flex-wrap items-center gap-x-1.5 text-xs text-muted-foreground">
        <BadgeCheck className="size-3.5" aria-hidden />
        Nguồn: {source ? (SOURCE_LABEL[source.kind] ?? source.kind) : "không rõ"}
        {source?.postedAt && <> · đăng ngày {formatDate(source.postedAt)}</>}
        {" · "}xác nhận {formatDate(priceList.confirmedAt)}
        {source?.url && (
          <>
            {" · "}
            <a
              href={source.url}
              target="_blank"
              rel="noopener noreferrer nofollow"
              className="inline-flex items-center gap-1 font-medium underline underline-offset-2 hover:text-primary"
            >
              {fanpage ? "xem bài gốc" : "xem nguồn"}
              <ExternalLink className="size-3" aria-hidden />
            </a>
          </>
        )}
      </p>
    </section>
  );
}
